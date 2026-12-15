package com.dataforge.studio.repository;

import com.dataforge.studio.util.AppPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;

/**
 * Manages the local SQLite application metadata database, schema migrations,
 * and default seed data for groups, snippets, and settings.
 */
public class MetadataDatabase {

    private static final Logger LOG = LoggerFactory.getLogger(MetadataDatabase.class);
    private final Path dbPath;
    private final String jdbcUrl;

    public MetadataDatabase() {
        this(AppPaths.getMetadataDbPath());
    }

    public MetadataDatabase(Path dbPath) {
        this.dbPath = dbPath;
        if (dbPath.getParent() != null) {
            AppPaths.ensureDirectory(dbPath.getParent());
        }
        this.jdbcUrl = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        initialize();
    }

    public Connection openConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("PRAGMA busy_timeout = 5000");
        }
        return conn;
    }

    public Path getDbPath() {
        return dbPath;
    }

    private void initialize() {
        try (Connection conn = openConnection()) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS schema_migrations (
                            version INTEGER PRIMARY KEY,
                            description TEXT NOT NULL,
                            applied_at TEXT NOT NULL
                        )
                        """);
            }

            int currentVersion = getCurrentMigrationVersion(conn);
            if (currentVersion < 1) {
                applyMigrationV1(conn);
                recordMigration(conn, 1, "Initial DataForge Studio metadata schema");
            }
            if (currentVersion < 2) {
                applyMigrationV2SeedData(conn);
                recordMigration(conn, 2, "Default connection groups and SQL snippets");
            }
            LOG.info("Metadata database ready at {}", dbPath.toAbsolutePath());
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize metadata SQLite database", e);
        }
    }

    private int getCurrentMigrationVersion(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private void recordMigration(Connection conn, int version, String description) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO schema_migrations(version, description, applied_at) VALUES (?, ?, ?)")) {
            ps.setInt(1, version);
            ps.setString(2, description);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    private void applyMigrationV1(Connection conn) throws SQLException {
        List<String> ddlStatements = List.of(
                """
                CREATE TABLE IF NOT EXISTS connection_groups (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL UNIQUE,
                    color_hex TEXT NOT NULL DEFAULT '#3B82F6',
                    sort_order INTEGER NOT NULL DEFAULT 0
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS connections (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    engine TEXT NOT NULL,
                    host TEXT DEFAULT 'localhost',
                    port INTEGER NOT NULL DEFAULT 0,
                    database_name TEXT DEFAULT '',
                    username TEXT DEFAULT '',
                    encrypted_password TEXT DEFAULT '',
                    custom_jdbc_url TEXT DEFAULT '',
                    use_custom_jdbc_url INTEGER NOT NULL DEFAULT 0,
                    ssl_enabled INTEGER NOT NULL DEFAULT 0,
                    ssl_mode TEXT DEFAULT 'prefer',
                    connection_timeout_sec INTEGER NOT NULL DEFAULT 15,
                    group_id INTEGER REFERENCES connection_groups(id) ON DELETE SET NULL,
                    favorite INTEGER NOT NULL DEFAULT 0,
                    color_tag TEXT DEFAULT '#3B82F6',
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    last_connected_at TEXT
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_connections_group ON connections(group_id)",
                "CREATE INDEX IF NOT EXISTS idx_connections_fav ON connections(favorite)",
                """
                CREATE TABLE IF NOT EXISTS saved_queries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    folder TEXT NOT NULL DEFAULT 'General',
                    connection_id INTEGER REFERENCES connections(id) ON DELETE SET NULL,
                    sql_text TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    favorite INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_saved_queries_folder ON saved_queries(folder)",
                "CREATE INDEX IF NOT EXISTS idx_saved_queries_conn ON saved_queries(connection_id)",
                """
                CREATE TABLE IF NOT EXISTS query_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    connection_id INTEGER,
                    connection_name TEXT NOT NULL,
                    database_name TEXT DEFAULT '',
                    sql_text TEXT NOT NULL,
                    query_type TEXT NOT NULL,
                    executed_at TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL DEFAULT 0,
                    rows_affected INTEGER NOT NULL DEFAULT 0,
                    success INTEGER NOT NULL DEFAULT 1,
                    error_message TEXT DEFAULT '',
                    favorite INTEGER NOT NULL DEFAULT 0
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_query_history_time ON query_history(executed_at DESC)",
                "CREATE INDEX IF NOT EXISTS idx_query_history_conn ON query_history(connection_id)",
                """
                CREATE TABLE IF NOT EXISTS query_snippets (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    category TEXT NOT NULL DEFAULT 'General',
                    trigger_prefix TEXT DEFAULT '',
                    sql_template TEXT NOT NULL,
                    description TEXT DEFAULT '',
                    built_in INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_query_snippets_cat ON query_snippets(category)",
                """
                CREATE TABLE IF NOT EXISTS favorites (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    item_type TEXT NOT NULL,
                    item_key TEXT NOT NULL,
                    connection_id INTEGER,
                    label TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    UNIQUE(item_type, item_key, connection_id)
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_favorites_type ON favorites(item_type)",
                """
                CREATE TABLE IF NOT EXISTS schema_diagrams (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    connection_id INTEGER REFERENCES connections(id) ON DELETE CASCADE,
                    schema_name TEXT DEFAULT '',
                    layout_json TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_schema_diagrams_conn ON schema_diagrams(connection_id)",
                """
                CREATE TABLE IF NOT EXISTS application_settings (
                    setting_key TEXT PRIMARY KEY,
                    setting_value TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
                """,
                """
                CREATE TABLE IF NOT EXISTS export_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    connection_id INTEGER,
                    format TEXT NOT NULL,
                    source_object TEXT NOT NULL,
                    target_path TEXT NOT NULL,
                    row_count INTEGER NOT NULL DEFAULT 0,
                    status TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_export_history_time ON export_history(created_at DESC)",
                """
                CREATE TABLE IF NOT EXISTS migration_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    source_label TEXT NOT NULL,
                    target_label TEXT NOT NULL,
                    migration_sql TEXT NOT NULL,
                    applied INTEGER NOT NULL DEFAULT 0,
                    status TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """,
                "CREATE INDEX IF NOT EXISTS idx_migration_history_time ON migration_history(created_at DESC)"
        );

        try (Statement st = conn.createStatement()) {
            for (String ddl : ddlStatements) {
                st.execute(ddl);
            }
        }
    }

    private void applyMigrationV2SeedData(Connection conn) throws SQLException {
        String[][] groups = {
                {"Local", "#38BDF8", "1"},
                {"Development", "#22C55E", "2"},
                {"Staging", "#F59E0B", "3"},
                {"Production", "#EF4444", "4"}
        };
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO connection_groups(name, color_hex, sort_order) VALUES (?, ?, ?)")) {
            for (String[] g : groups) {
                ps.setString(1, g[0]);
                ps.setString(2, g[1]);
                ps.setInt(3, Integer.parseInt(g[2]));
                ps.executeUpdate();
            }
        }

        String now = Instant.now().toString();
        String[][] snippets = {
                {"Select Top Rows", "Queries", "sel", "SELECT *\nFROM table_name\nORDER BY 1 DESC\nLIMIT 100;", "Select first 100 rows ordered by first column"},
                {"Common Table Expression", "Queries", "cte", "WITH cte_name AS (\n    SELECT id, name\n    FROM table_name\n    WHERE active = 1\n)\nSELECT *\nFROM cte_name;", "Standard WITH common table expression template"},
                {"Inner Join", "Joins", "join", "SELECT a.*, b.*\nFROM table_a a\nINNER JOIN table_b b ON b.a_id = a.id\nWHERE a.id IS NOT NULL;", "Join two related tables by key"},
                {"Group & Aggregate", "Analytics", "grp", "SELECT category, COUNT(*) AS total_count\nFROM table_name\nGROUP BY category\nHAVING COUNT(*) > 1\nORDER BY total_count DESC;", "Aggregate count with HAVING filter"},
                {"Create Table", "DDL", "ctbl", "CREATE TABLE new_table (\n    id INTEGER PRIMARY KEY,\n    name VARCHAR(120) NOT NULL,\n    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP\n);", "Standard CREATE TABLE statement"},
                {"Create Index", "DDL", "cidx", "CREATE INDEX idx_table_column\nON table_name (column_name);", "Create secondary index on a column"},
                {"Transaction Block", "Transactions", "txn", "BEGIN;\nUPDATE table_name SET status = 'updated' WHERE id = 1;\n-- COMMIT; or ROLLBACK;", "Safe transaction wrapper"}
        };

        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO query_snippets(name, category, trigger_prefix, sql_template, description, built_in, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, 1, ?)")) {
            for (String[] s : snippets) {
                ps.setString(1, s[0]);
                ps.setString(2, s[1]);
                ps.setString(3, s[2]);
                ps.setString(4, s[3]);
                ps.setString(5, s[4]);
                ps.setString(6, now);
                ps.executeUpdate();
            }
        }
    }
}
