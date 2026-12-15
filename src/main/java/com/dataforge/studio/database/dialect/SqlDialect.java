package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.ForeignKeyMetadata;
import com.dataforge.studio.model.TableMetadata;

import java.util.List;

/**
 * Engine-specific SQL generation, JDBC URL construction, and capability abstraction.
 */
public interface SqlDialect {

    DatabaseEngine getEngine();

    String buildJdbcUrl(ConnectionProfile profile);

    String getDefaultSchema(ConnectionProfile profile);

    List<String> getCommonDataTypes();

    String generateCreateTableSql(TableMetadata table);

    String generateRenameTableSql(String schema, String oldName, String newName);

    String generateDropTableSql(String schema, String tableName);

    String generateAddColumnSql(String schema, String tableName, ColumnMetadata column);

    String generateDropColumnSql(String schema, String tableName, String columnName);

    String buildSelectPageSql(String schema, String tableName, String whereClause,
                              String orderByClause, int limit, int offset);

    String buildExplainSql(String sql);

    default String qualifyTable(String schema, String tableName) {
        DatabaseEngine engine = getEngine();
        if (schema != null && !schema.isBlank() && engine.isSupportsSchemas()) {
            return engine.quoteIdentifier(schema) + "." + engine.quoteIdentifier(tableName);
        }
        return engine.quoteIdentifier(tableName);
    }

    default String formatColumnDefinition(ColumnMetadata col) {
        StringBuilder sb = new StringBuilder();
        sb.append(getEngine().quoteIdentifier(col.getName())).append(" ");
        sb.append(col.getFormattedType());
        if (col.isAutoIncrement()) {
            sb.append(" ").append(getAutoIncrementKeyword());
        }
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

    default String appendForeignKeyConstraints(TableMetadata table, List<String> lines) {
        for (ForeignKeyMetadata fk : table.getForeignKeys()) {
            String fkName = fk.getName() != null && !fk.getName().isBlank()
                    ? "CONSTRAINT " + getEngine().quoteIdentifier(fk.getName()) + " "
                    : "";
            String target = qualifyTable(fk.getTargetSchema(), fk.getTargetTable());
            StringBuilder fkDef = new StringBuilder("    ");
            fkDef.append(fkName)
                    .append("FOREIGN KEY (").append(getEngine().quoteIdentifier(fk.getSourceColumn())).append(") ")
                    .append("REFERENCES ").append(target)
                    .append(" (").append(getEngine().quoteIdentifier(fk.getTargetColumn())).append(")");
            if (fk.getDeleteRule() != null && !fk.getDeleteRule().isBlank()) {
                fkDef.append(" ON DELETE ").append(fk.getDeleteRule());
            }
            if (fk.getUpdateRule() != null && !fk.getUpdateRule().isBlank()) {
                fkDef.append(" ON UPDATE ").append(fk.getUpdateRule());
            }
            lines.add(fkDef.toString());
        }
        return "";
    }

    String getAutoIncrementKeyword();
}
