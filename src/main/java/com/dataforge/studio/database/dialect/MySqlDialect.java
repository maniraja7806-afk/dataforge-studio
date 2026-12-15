package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.ConstraintMetadata;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.TableMetadata;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class MySqlDialect implements SqlDialect {

    private final DatabaseEngine engine;

    public MySqlDialect() {
        this(DatabaseEngine.MYSQL);
    }

    protected MySqlDialect(DatabaseEngine engine) {
        this.engine = engine;
    }

    @Override
    public DatabaseEngine getEngine() {
        return engine;
    }

    @Override
    public String buildJdbcUrl(ConnectionProfile profile) {
        if (profile.isUseCustomJdbcUrl() && profile.getCustomJdbcUrl() != null
                && !profile.getCustomJdbcUrl().isBlank()) {
            return profile.getCustomJdbcUrl().trim();
        }
        String host = profile.getHost() == null || profile.getHost().isBlank() ? "localhost" : profile.getHost().trim();
        int port = profile.getPort() > 0 ? profile.getPort() : engine.getDefaultPort();
        String db = profile.getDatabaseName() == null ? "" : profile.getDatabaseName().trim();
        int timeoutMs = Math.max(5, profile.getConnectionTimeoutSeconds()) * 1000;
        String prefix = engine == DatabaseEngine.MARIADB ? "jdbc:mariadb" : "jdbc:mysql";
        StringBuilder url = new StringBuilder(String.format("%s://%s:%d/%s", prefix, host, port, db));
        url.append("?connectTimeout=").append(timeoutMs);
        if (engine == DatabaseEngine.MYSQL) {
            url.append("&useSSL=").append(profile.isSslEnabled());
            url.append("&allowPublicKeyRetrieval=true");
        } else if (profile.isSslEnabled()) {
            url.append("&sslMode=").append(profile.getSslMode() == null ? "trust" : profile.getSslMode());
        }
        return url.toString();
    }

    @Override
    public String getDefaultSchema(ConnectionProfile profile) {
        return profile.getDatabaseName();
    }

    @Override
    public List<String> getCommonDataTypes() {
        return List.of("INT", "BIGINT", "SMALLINT", "TINYINT(1)",
                "VARCHAR(255)", "TEXT", "LONGTEXT", "DECIMAL(12,2)", "DOUBLE",
                "BOOLEAN", "DATE", "DATETIME", "TIMESTAMP", "JSON", "BLOB");
    }

    @Override
    public String getAutoIncrementKeyword() {
        return "AUTO_INCREMENT";
    }

    @Override
    public String generateCreateTableSql(TableMetadata table) {
        List<String> lines = new ArrayList<>();
        for (ColumnMetadata col : table.getColumns()) {
            lines.add("    " + formatColumnDefinition(col));
        }
        List<String> pks = table.getPrimaryKeyColumns();
        if (!pks.isEmpty()) {
            String pkCols = pks.stream()
                    .map(getEngine()::quoteIdentifier)
                    .collect(Collectors.joining(", "));
            lines.add("    PRIMARY KEY (" + pkCols + ")");
        }
        appendForeignKeyConstraints(table, lines);
        for (ConstraintMetadata c : table.getConstraints()) {
            if (c.getKind() == ConstraintMetadata.Kind.CHECK && c.getExpression() != null && !c.getExpression().isBlank()) {
                lines.add("    CHECK (" + c.getExpression() + ")");
            }
        }
        return "CREATE TABLE " + qualifyTable(table.getSchema(), table.getName()) + " (\n"
                + String.join(",\n", lines)
                + "\n);";
    }

    @Override
    public String generateRenameTableSql(String schema, String oldName, String newName) {
        return "RENAME TABLE " + qualifyTable(schema, oldName)
                + " TO " + qualifyTable(schema, newName) + ";";
    }

    @Override
    public String generateDropTableSql(String schema, String tableName) {
        return "DROP TABLE IF EXISTS " + qualifyTable(schema, tableName) + ";";
    }

    @Override
    public String generateAddColumnSql(String schema, String tableName, ColumnMetadata column) {
        return "ALTER TABLE " + qualifyTable(schema, tableName)
                + " ADD COLUMN " + formatColumnDefinition(column) + ";";
    }

    @Override
    public String generateDropColumnSql(String schema, String tableName, String columnName) {
        return "ALTER TABLE " + qualifyTable(schema, tableName)
                + " DROP COLUMN " + getEngine().quoteIdentifier(columnName) + ";";
    }

    @Override
    public String buildSelectPageSql(String schema, String tableName, String whereClause,
                                     String orderByClause, int limit, int offset) {
        StringBuilder sb = new StringBuilder("SELECT * FROM ")
                .append(qualifyTable(schema, tableName));
        if (whereClause != null && !whereClause.isBlank()) {
            sb.append(" WHERE ").append(whereClause.trim());
        }
        if (orderByClause != null && !orderByClause.isBlank()) {
            sb.append(" ORDER BY ").append(orderByClause.trim());
        }
        sb.append(" LIMIT ").append(limit).append(" OFFSET ").append(Math.max(0, offset));
        return sb.toString();
    }

    @Override
    public String buildExplainSql(String sql) {
        return "EXPLAIN " + sql.trim();
    }
}
