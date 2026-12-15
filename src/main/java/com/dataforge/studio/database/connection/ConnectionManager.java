package com.dataforge.studio.database.connection;

import com.dataforge.studio.database.dialect.DialectRegistry;
import com.dataforge.studio.database.dialect.SqlDialect;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.repository.ConnectionRepository;
import com.dataforge.studio.security.CredentialMasker;
import com.dataforge.studio.security.CredentialVault;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages connection profile validation, credential protection, JDBC connection testing,
 * HikariCP pools, active sessions, and credential-free profile export.
 */
public class ConnectionManager {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectionManager.class);

    public record ConnectionTestResult(boolean success, String message, String serverVersion, long latencyMs) {
    }

    private final ConnectionRepository repository;
    private final CredentialVault credentialVault;
    private final Map<Long, ActiveConnectionSession> activeSessions = new ConcurrentHashMap<>();
    private final ObjectMapper jsonMapper;

    public ConnectionManager(ConnectionRepository repository, CredentialVault credentialVault) {
        this.repository = repository;
        this.credentialVault = credentialVault;
        this.jsonMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .enable(SerializationFeature.INDENT_OUTPUT);
    }

    public List<String> validateProfile(ConnectionProfile profile) {
        java.util.ArrayList<String> errors = new java.util.ArrayList<>();
        if (profile == null) {
            errors.add("Connection profile cannot be null.");
            return errors;
        }
        if (profile.getName() == null || profile.getName().isBlank()) {
            errors.add("Connection name is required.");
        }
        if (profile.getEngine() == null) {
            errors.add("Database engine is required.");
            return errors;
        }
        if (profile.isUseCustomJdbcUrl()) {
            if (profile.getCustomJdbcUrl() == null || profile.getCustomJdbcUrl().isBlank()) {
                errors.add("Custom JDBC URL is required when custom URL mode is enabled.");
            }
        } else if (profile.getEngine() == DatabaseEngine.SQLITE) {
            if (profile.getDatabaseName() == null || profile.getDatabaseName().isBlank()) {
                errors.add("SQLite database file path (or ':memory:') is required.");
            }
        } else {
            if (profile.getHost() == null || profile.getHost().isBlank()) {
                errors.add("Host is required for " + profile.getEngine().getDisplayName() + ".");
            }
            if (profile.getPort() <= 0 || profile.getPort() > 65535) {
                errors.add("Port must be between 1 and 65535.");
            }
        }
        if (profile.getConnectionTimeoutSeconds() < 1 || profile.getConnectionTimeoutSeconds() > 300) {
            errors.add("Connection timeout must be between 1 and 300 seconds.");
        }
        return errors;
    }

    public ConnectionProfile saveProfile(ConnectionProfile profile, String plainPassword, boolean updatePassword) {
        List<String> errors = validateProfile(profile);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errors));
        }
        if (updatePassword) {
            if (plainPassword != null && !plainPassword.isEmpty()) {
                profile.setEncryptedPassword(credentialVault.protect(plainPassword));
                profile.setTransientPassword(plainPassword);
            } else {
                profile.setEncryptedPassword("");
                profile.setTransientPassword("");
            }
        }
        return repository.save(profile);
    }

    public String resolvePassword(ConnectionProfile profile) {
        if (profile.getTransientPassword() != null && !profile.getTransientPassword().isEmpty()) {
            return profile.getTransientPassword();
        }
        if (profile.getEncryptedPassword() != null && !profile.getEncryptedPassword().isBlank()) {
            return credentialVault.unprotect(profile.getEncryptedPassword());
        }
        return "";
    }

    public ConnectionTestResult testConnection(ConnectionProfile profile, String overridePlainPassword) {
        List<String> errors = validateProfile(profile);
        if (!errors.isEmpty()) {
            return new ConnectionTestResult(false, String.join("\n", errors), "", 0);
        }

        SqlDialect dialect = DialectRegistry.forEngine(profile.getEngine());
        String jdbcUrl = dialect.buildJdbcUrl(profile);
        String password = overridePlainPassword != null ? overridePlainPassword : resolvePassword(profile);
        int timeoutSec = Math.max(2, profile.getConnectionTimeoutSeconds());

        long start = System.nanoTime();
        try {
            Class.forName(profile.getEngine().getDriverClassName());
            DriverManager.setLoginTimeout(timeoutSec);
            Properties props = buildDriverProperties(profile, password);
            try (Connection conn = DriverManager.getConnection(jdbcUrl, props)) {
                if (!conn.isValid(timeoutSec)) {
                    return new ConnectionTestResult(false, "Connection opened but validation failed.", "", 0);
                }
                var meta = conn.getMetaData();
                String version = meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
                long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
                LOG.info("Connection test succeeded for '{}' ({}) in {} ms",
                        profile.getName(), CredentialMasker.maskJdbcUrl(jdbcUrl), elapsedMs);
                return new ConnectionTestResult(true, "Connection successful.", version, elapsedMs);
            }
        } catch (Exception e) {
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
            String safeMsg = CredentialMasker.maskJdbcUrl(e.getMessage());
            LOG.warn("Connection test failed for '{}' ({}): {}",
                    profile.getName(), CredentialMasker.maskJdbcUrl(jdbcUrl), safeMsg);
            return new ConnectionTestResult(false, safeMsg == null ? e.getClass().getSimpleName() : safeMsg, "", elapsedMs);
        }
    }

    public ActiveConnectionSession connect(ConnectionProfile profile) throws SQLException {
        if (profile.getId() > 0 && activeSessions.containsKey(profile.getId())) {
            ActiveConnectionSession existing = activeSessions.get(profile.getId());
            if (existing != null && existing.isConnected()) {
                return existing;
            }
            disconnect(profile.getId());
        }

        profile.setStatus(ConnectionProfile.Status.CONNECTING);
        profile.setLastError(null);

        SqlDialect dialect = DialectRegistry.forEngine(profile.getEngine());
        String jdbcUrl = dialect.buildJdbcUrl(profile);
        String password = resolvePassword(profile);
        int timeoutSec = Math.max(2, profile.getConnectionTimeoutSeconds());

        try {
            Class.forName(profile.getEngine().getDriverClassName());
            DriverManager.setLoginTimeout(timeoutSec);
            Properties props = buildDriverProperties(profile, password);

            Connection sessionConn = DriverManager.getConnection(jdbcUrl, props);
            if (profile.getEngine() == DatabaseEngine.SQLITE) {
                try (Statement st = sessionConn.createStatement()) {
                    st.execute("PRAGMA foreign_keys = ON");
                    st.execute("PRAGMA busy_timeout = 5000");
                }
            }

            HikariDataSource ds = null;
            if (profile.getEngine() != DatabaseEngine.SQLITE) {
                HikariConfig cfg = new HikariConfig();
                cfg.setJdbcUrl(jdbcUrl);
                if (profile.getUsername() != null && !profile.getUsername().isBlank()) {
                    cfg.setUsername(profile.getUsername());
                }
                if (password != null && !password.isEmpty()) {
                    cfg.setPassword(password);
                }
                cfg.setMaximumPoolSize(4);
                cfg.setMinimumIdle(1);
                cfg.setConnectionTimeout(timeoutSec * 1000L);
                cfg.setPoolName("DataForgePool-" + profile.getId());
                ds = new HikariDataSource(cfg);
            }

            ActiveConnectionSession session = new ActiveConnectionSession(profile, dialect, ds, sessionConn);
            if (profile.getId() > 0) {
                activeSessions.put(profile.getId(), session);
                repository.updateLastConnected(profile.getId());
            }
            profile.setStatus(ConnectionProfile.Status.CONNECTED);
            LOG.info("Connected to '{}' ({})", profile.getName(), CredentialMasker.maskJdbcUrl(jdbcUrl));
            return session;
        } catch (ClassNotFoundException e) {
            profile.setStatus(ConnectionProfile.Status.ERROR);
            profile.setLastError("JDBC driver class not found: " + e.getMessage());
            throw new SQLException("JDBC driver missing: " + e.getMessage(), e);
        } catch (SQLException e) {
            profile.setStatus(ConnectionProfile.Status.ERROR);
            profile.setLastError(CredentialMasker.maskJdbcUrl(e.getMessage()));
            LOG.warn("Failed to connect to '{}': {}", profile.getName(), profile.getLastError());
            throw e;
        }
    }

    public void disconnect(long connectionId) {
        ActiveConnectionSession session = activeSessions.remove(connectionId);
        if (session != null) {
            session.close();
            session.getProfile().setStatus(ConnectionProfile.Status.DISCONNECTED);
            LOG.info("Disconnected '{}'", session.getProfile().getName());
        }
    }

    public ActiveConnectionSession reconnect(ConnectionProfile profile) throws SQLException {
        if (profile.getId() > 0) {
            disconnect(profile.getId());
        }
        return connect(profile);
    }

    public Optional<ActiveConnectionSession> getSession(long connectionId) {
        ActiveConnectionSession s = activeSessions.get(connectionId);
        if (s != null && s.isConnected()) {
            return Optional.of(s);
        }
        return Optional.empty();
    }

    public Collection<ActiveConnectionSession> getActiveSessions() {
        return activeSessions.values();
    }

    public void exportProfilesWithoutCredentials(List<ConnectionProfile> profiles, Path targetFile) throws IOException {
        jsonMapper.writeValue(targetFile.toFile(), profiles);
        LOG.info("Exported {} connection profile(s) without credentials to {}", profiles.size(), targetFile);
    }

    public List<ConnectionProfile> importProfiles(Path sourceFile) throws IOException {
        ConnectionProfile[] arr = jsonMapper.readValue(sourceFile.toFile(), ConnectionProfile[].class);
        List<ConnectionProfile> imported = new java.util.ArrayList<>();
        for (ConnectionProfile p : arr) {
            p.setId(0);
            p.setEncryptedPassword("");
            p.setTransientPassword("");
            imported.add(repository.save(p));
        }
        return imported;
    }

    public void closeAll() {
        for (Long id : List.copyOf(activeSessions.keySet())) {
            disconnect(id);
        }
    }

    private Properties buildDriverProperties(ConnectionProfile profile, String password) {
        Properties props = new Properties();
        if (profile.getEngine() != DatabaseEngine.SQLITE) {
            if (profile.getUsername() != null && !profile.getUsername().isBlank()) {
                props.setProperty("user", profile.getUsername().trim());
            }
            if (password != null && !password.isEmpty()) {
                props.setProperty("password", password);
            }
        }
        return props;
    }
}
