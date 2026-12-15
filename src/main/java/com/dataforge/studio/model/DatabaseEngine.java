package com.dataforge.studio.model;

/**
 * Supported database engines with JDBC driver metadata and capability flags.
 */
public enum DatabaseEngine {
    SQLITE(
            "SQLite",
            "org.sqlite.JDBC",
            0,
            "jdbc:sqlite:%s",
            "\"",
            false,
            false,
            false,
            true,
            true,
            true,
            "EXPLAIN QUERY PLAN "
    ),
    POSTGRESQL(
            "PostgreSQL",
            "org.postgresql.Driver",
            5432,
            "jdbc:postgresql://%s:%d/%s",
            "\"",
            true,
            true,
            true,
            true,
            true,
            true,
            "EXPLAIN (ANALYZE false, FORMAT TEXT) "
    ),
    MYSQL(
            "MySQL",
            "com.mysql.cj.jdbc.Driver",
            3306,
            "jdbc:mysql://%s:%d/%s",
            "`",
            true,
            true,
            false,
            true,
            true,
            true,
            "EXPLAIN "
    ),
    MARIADB(
            "MariaDB",
            "org.mariadb.jdbc.Driver",
            3306,
            "jdbc:mariadb://%s:%d/%s",
            "`",
            true,
            true,
            false,
            true,
            true,
            true,
            "EXPLAIN "
    ),
    SQLSERVER(
            "Microsoft SQL Server",
            "com.microsoft.sqlserver.jdbc.SQLServerDriver",
            1433,
            "jdbc:sqlserver://%s:%d;databaseName=%s",
            "\"",
            true,
            true,
            true,
            true,
            true,
            true,
            "SET SHOWPLAN_TEXT ON"
    );

    private final String displayName;
    private final String driverClassName;
    private final int defaultPort;
    private final String urlTemplate;
    private final String quoteChar;
    private final boolean networkEngine;
    private final boolean supportsSchemas;
    private final boolean supportsSequences;
    private final boolean supportsProcedures;
    private final boolean supportsTransactions;
    private final boolean supportsSsl;
    private final String explainPrefix;

    DatabaseEngine(
            String displayName,
            String driverClassName,
            int defaultPort,
            String urlTemplate,
            String quoteChar,
            boolean networkEngine,
            boolean supportsSchemas,
            boolean supportsSequences,
            boolean supportsProcedures,
            boolean supportsTransactions,
            boolean supportsSsl,
            String explainPrefix
    ) {
        this.displayName = displayName;
        this.driverClassName = driverClassName;
        this.defaultPort = defaultPort;
        this.urlTemplate = urlTemplate;
        this.quoteChar = quoteChar;
        this.networkEngine = networkEngine;
        this.supportsSchemas = supportsSchemas;
        this.supportsSequences = supportsSequences;
        this.supportsProcedures = supportsProcedures;
        this.supportsTransactions = supportsTransactions;
        this.supportsSsl = supportsSsl;
        this.explainPrefix = explainPrefix;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDriverClassName() {
        return driverClassName;
    }

    public int getDefaultPort() {
        return defaultPort;
    }

    public String getUrlTemplate() {
        return urlTemplate;
    }

    public String getQuoteChar() {
        return quoteChar;
    }

    public boolean isNetworkEngine() {
        return networkEngine;
    }

    public boolean isSupportsSchemas() {
        return supportsSchemas;
    }

    public boolean isSupportsSequences() {
        return supportsSequences;
    }

    public boolean isSupportsProcedures() {
        return supportsProcedures;
    }

    public boolean isSupportsTransactions() {
        return supportsTransactions;
    }

    public boolean isSupportsSsl() {
        return supportsSsl;
    }

    public String getExplainPrefix() {
        return explainPrefix;
    }

    public String quoteIdentifier(String identifier) {
        if (identifier == null) {
            return "";
        }
        String escaped = identifier.replace(quoteChar, quoteChar + quoteChar);
        return quoteChar + escaped + quoteChar;
    }

    public static DatabaseEngine fromString(String value) {
        if (value == null) {
            return SQLITE;
        }
        for (DatabaseEngine engine : values()) {
            if (engine.name().equalsIgnoreCase(value) || engine.displayName.equalsIgnoreCase(value)) {
                return engine;
            }
        }
        return SQLITE;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
