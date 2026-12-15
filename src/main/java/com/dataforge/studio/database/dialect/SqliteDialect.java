package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.ConstraintMetadata;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.TableMetadata;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class SqliteDialect implements SqlDialect {

    @Override
    public DatabaseEngine getEngine() {
        return DatabaseEngine.SQLITE;
    }

    @Override
    public String buildJdbcUrl(ConnectionProfile profile) {
        if (profile.isUseCustomJdbcUrl() && profile.getCustomJdbcUrl() != null
                && !profile.getCustomJdbcUrl().isBlank()) {
            return profile.getCustomJdbcUrl().trim();
        }
        String db = profile.getDatabaseName() == null || profile.getDatabaseName().isBlank()
                ? ":memory:"
                : profile.getDatabaseName().trim();
        return "jdbc:sqlite:" + db;
    }

    @Override
    public String getDefaultSchema(ConnectionProfile profile) {
        return "main";
    }

    @Override
    public List<String> getCommonDataTypes() {
        return List.of("INTEGER", "TEXT", "REAL", "BLOB", "NUMERIC", "BOOLEAN", "DATETIME");
    }

    @Override
    public String getAutoIncrementKeyword() {
        return "AUTOINCREMENT";
    }

    @Override
    public String formatColumnDefinition(ColumnMetadata col) {
        StringBuilder sb = new StringBuilder();
        sb.append(getEngine().quoteIdentifier(col.getName())).append(" ");
        if (col.isPrimaryKey() && col.isAutoIncrement()) {
            sb.append("INTEGER PRIMARY KEY AUTOINCREMENT");
            return sb.toString();
        }
        sb.append(col.getFormattedType());
        if (!col.isNullable()) {
            sb.append(" NOT NULL");
        }
        if (col.getDefaultValue() != null && !col.getDefaultValue().isBlank()) {
            sb.append(" DEFAULT ").append(col.getDefaultValue().trim());
        }
        if (col.isUnique() && !col.isPrimaryKey()) {
            sb.append(" UNIQUE");
        }
        return sb.toString();
    }

    @Override
    public String generateCreateTableSql(TableMetadata table) {
        List<String> lines = new ArrayList<>();
        boolean pkHandledInline = table.getColumns().stream()
                .anyMatch(c -> c.isPrimaryKey() && c.isAutoIncrement());

        for (ColumnMetadata col : table.getColumns()) {
            lines.add("    " + formatColumnDefinition(col));
        }

        if (!pkHandledInline) {
            List<String> pks = table.getPrimaryKeyColumns();
            if (!pks.isEmpty()) {
                String pkCols = pks.stream()
                        .map(getEngine()::quoteIdentifier)
                        .collect(Collectors.joining(", "));
                lines.add("    PRIMARY KEY (" + pkCols + ")");
            }
        }

        appendForeignKeyConstraints(table, lines);

        for (ConstraintMetadata c : table.getConstraints()) {
            if (c.getKind() == ConstraintMetadata.Kind.CHECK && c.getExpression() != null && !c.getExpression().isBlank()) {
                lines.add("    CHECK (" + c.getExpression() + ")");
            }
        }

        return "CREATE TABLE " + getEngine().quoteIdentifier(table.getName()) + " (\n"
                + String.join(",\n", lines)
                + "\n);";
    }

    @Override
    public String generateRenameTableSql(String schema, String oldName, String newName) {
        return "ALTER TABLE " + getEngine().quoteIdentifier(oldName)
                + " RENAME TO " + getEngine().quoteIdentifier(newName) + ";";
    }

    @Override
    public String generateDropTableSql(String schema, String tableName) {
        return "DROP TABLE IF EXISTS " + getEngine().quoteIdentifier(tableName) + ";";
    }

    @Override
    public String generateAddColumnSql(String schema, String tableName, ColumnMetadata column) {
        return "ALTER TABLE " + getEngine().quoteIdentifier(tableName)
                + " ADD COLUMN " + formatColumnDefinition(column) + ";";
    }

    @Override
    public String generateDropColumnSql(String schema, String tableName, String columnName) {
        return "ALTER TABLE " + getEngine().quoteIdentifier(tableName)
                + " DROP COLUMN " + getEngine().quoteIdentifier(columnName) + ";";
    }

    @Override
    public String buildSelectPageSql(String schema, String tableName, String whereClause,
                                     String orderByClause, int limit, int offset) {
        StringBuilder sb = new StringBuilder("SELECT * FROM ")
                .append(getEngine().quoteIdentifier(tableName));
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
        return "EXPLAIN QUERY PLAN " + sql.trim();
    }
}
