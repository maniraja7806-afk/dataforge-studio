package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.ConstraintMetadata;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.TableMetadata;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class SqlServerDialect implements SqlDialect {

    @Override
    public DatabaseEngine getEngine() {
        return DatabaseEngine.SQLSERVER;
    }

    @Override
    public String buildJdbcUrl(ConnectionProfile profile) {
        if (profile.isUseCustomJdbcUrl() && profile.getCustomJdbcUrl() != null
                && !profile.getCustomJdbcUrl().isBlank()) {
            return profile.getCustomJdbcUrl().trim();
        }
        String host = profile.getHost() == null || profile.getHost().isBlank() ? "localhost" : profile.getHost().trim();
        int port = profile.getPort() > 0 ? profile.getPort() : DatabaseEngine.SQLSERVER.getDefaultPort();
        String db = profile.getDatabaseName() == null ? "master" : profile.getDatabaseName().trim();
        int timeoutSec = Math.max(5, profile.getConnectionTimeoutSeconds());
        StringBuilder url = new StringBuilder(
                String.format("jdbc:sqlserver://%s:%d;databaseName=%s;loginTimeout=%d", host, port, db, timeoutSec));
        if (profile.isSslEnabled()) {
            url.append(";encrypt=true");
            if ("trust".equalsIgnoreCase(profile.getSslMode())) {
                url.append(";trustServerCertificate=true");
            }
        } else {
            url.append(";encrypt=false");
        }
        return url.toString();
    }

    @Override
    public String getDefaultSchema(ConnectionProfile profile) {
        return "dbo";
    }

    @Override
    public List<String> getCommonDataTypes() {
        return List.of("INT", "BIGINT", "SMALLINT", "BIT",
                "NVARCHAR(255)", "VARCHAR(255)", "NVARCHAR(MAX)", "DECIMAL(12,2)", "FLOAT",
                "DATE", "DATETIME2", "DATETIMEOFFSET", "UNIQUEIDENTIFIER", "VARBINARY(MAX)");
    }

    @Override
    public String getAutoIncrementKeyword() {
        return "IDENTITY(1,1)";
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
        String qualifiedOld = (schema != null && !schema.isBlank()) ? schema + "." + oldName : oldName;
        return "EXEC sp_rename '" + qualifiedOld.replace("'", "''") + "', '"
                + newName.replace("'", "''") + "';";
    }

    @Override
    public String generateDropTableSql(String schema, String tableName) {
        return "DROP TABLE IF EXISTS " + qualifyTable(schema, tableName) + ";";
    }

    @Override
    public String generateAddColumnSql(String schema, String tableName, ColumnMetadata column) {
        return "ALTER TABLE " + qualifyTable(schema, tableName)
                + " ADD " + formatColumnDefinition(column) + ";";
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
        } else {
            sb.append(" ORDER BY (SELECT NULL)");
        }
        sb.append(" OFFSET ").append(Math.max(0, offset)).append(" ROWS FETCH NEXT ").append(limit).append(" ROWS ONLY");
        return sb.toString();
    }

    @Override
    public String buildExplainSql(String sql) {
        return "SET SHOWPLAN_TEXT ON;\n" + sql.trim() + "\nSET SHOWPLAN_TEXT OFF;";
    }
}
