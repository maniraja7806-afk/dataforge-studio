package com.dataforge.studio.database.connection;

import com.dataforge.studio.database.dialect.SqlDialect;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Represents an open, active database session with dedicated transaction state
 * and optional HikariCP pooling for background metadata reads.
 */
public class ActiveConnectionSession implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ActiveConnectionSession.class);

    private final ConnectionProfile profile;
    private final SqlDialect dialect;
    private final HikariDataSource dataSource;
    private final Connection sessionConnection;
    private final AtomicReference<Statement> runningStatement = new AtomicReference<>();

    private volatile boolean autoCommit = true;
    private volatile boolean pendingChanges = false;
    private volatile String activeDatabase;
    private volatile String activeSchema;
    private String serverProductName = "";
    private String serverProductVersion = "";

    public ActiveConnectionSession(ConnectionProfile profile,
                                   SqlDialect dialect,
                                   HikariDataSource dataSource,
                                   Connection sessionConnection) throws SQLException {
        this.profile = profile;
        this.dialect = dialect;
        this.dataSource = dataSource;
        this.sessionConnection = sessionConnection;
        this.activeDatabase = profile.getDatabaseName();
        this.activeSchema = dialect.getDefaultSchema(profile);
        this.autoCommit = sessionConnection.getAutoCommit();
        try {
            var meta = sessionConnection.getMetaData();
            this.serverProductName = meta.getDatabaseProductName();
            this.serverProductVersion = meta.getDatabaseProductVersion();
        } catch (SQLException ignored) {
        }
    }

    public ConnectionProfile getProfile() {
        return profile;
    }

    public SqlDialect getDialect() {
        return dialect;
    }

    public DatabaseEngine getEngine() {
        return profile.getEngine();
    }

    public Connection getSessionConnection() {
        return sessionConnection;
    }

    /**
     * Borrows a connection for read-only metadata inspection.
     * For SQLite, returns a synchronized wrapper or borrows carefully to respect SQLite locking.
     */
    public Connection borrowMetadataConnection() throws SQLException {
        if (profile.getEngine() == DatabaseEngine.SQLITE || dataSource == null) {
            return sessionConnection;
        }
        return dataSource.getConnection();
    }

    public boolean shouldCloseMetadataConnection(Connection conn) {
        return conn != null && conn != sessionConnection;
    }

    public boolean isConnected() {
        try {
            return sessionConnection != null && !sessionConnection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    public synchronized void beginTransaction() throws SQLException {
        if (sessionConnection.getAutoCommit()) {
            sessionConnection.setAutoCommit(false);
        }
        this.autoCommit = false;
    }

    public synchronized void commit() throws SQLException {
        if (!sessionConnection.getAutoCommit()) {
            sessionConnection.commit();
        }
        this.pendingChanges = false;
    }

    public synchronized void rollback() throws SQLException {
        if (!sessionConnection.getAutoCommit()) {
            sessionConnection.rollback();
        }
        this.pendingChanges = false;
    }

    public synchronized void setAutoCommit(boolean autoCommit) throws SQLException {
        if (this.autoCommit == autoCommit) {
            return;
        }
        if (autoCommit && pendingChanges) {
            sessionConnection.commit();
            pendingChanges = false;
        }
        sessionConnection.setAutoCommit(autoCommit);
        this.autoCommit = autoCommit;
    }

    public boolean isAutoCommit() {
        return autoCommit;
    }

    public boolean isInTransaction() {
        return !autoCommit;
    }

    public boolean hasPendingChanges() {
        return pendingChanges;
    }

    public void markPendingChanges() {
        if (!autoCommit) {
            this.pendingChanges = true;
        }
    }

    public void setRunningStatement(Statement stmt) {
        runningStatement.set(stmt);
    }

    public void clearRunningStatement(Statement stmt) {
        runningStatement.compareAndSet(stmt, null);
    }

    public boolean cancelRunningQuery() {
        Statement stmt = runningStatement.get();
        if (stmt != null) {
            try {
                stmt.cancel();
                return true;
            } catch (SQLException e) {
                LOG.warn("Query cancellation not supported or failed: {}", e.getMessage());
            }
        }
        return false;
    }

    public String getActiveDatabase() {
        return activeDatabase;
    }

    public void setActiveDatabase(String activeDatabase) {
        this.activeDatabase = activeDatabase;
    }

    public String getActiveSchema() {
        return activeSchema;
    }

    public void setActiveSchema(String activeSchema) {
        this.activeSchema = activeSchema;
    }

    public String getServerProductName() {
        return serverProductName;
    }

    public String getServerProductVersion() {
        return serverProductVersion;
    }

    @Override
    public void close() {
        try {
            if (sessionConnection != null && !sessionConnection.isClosed()) {
                if (!sessionConnection.getAutoCommit() && pendingChanges) {
                    try {
                        sessionConnection.rollback();
                    } catch (SQLException ignored) {
                    }
                }
                sessionConnection.close();
            }
        } catch (SQLException e) {
            LOG.warn("Error closing session connection for {}: {}", profile.getName(), e.getMessage());
        }
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
