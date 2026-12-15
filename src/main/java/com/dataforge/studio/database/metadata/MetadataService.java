package com.dataforge.studio.database.metadata;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.DatabaseObjectType;
import com.dataforge.studio.model.ForeignKeyMetadata;
import com.dataforge.studio.model.IndexMetadata;
import com.dataforge.studio.model.TableMetadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retrieves real database metadata (databases, schemas, tables, views, columns,
 * indexes, foreign keys, triggers, sequences, functions, procedures) via JDBC.
 */
public class MetadataService {

    private static final Logger LOG = LoggerFactory.getLogger(MetadataService.class);

    public List<String> getDatabases(ActiveConnectionSession session) throws SQLException {
        List<String> databases = new ArrayList<>();
        DatabaseEngine engine = session.getEngine();
        if (engine == DatabaseEngine.SQLITE) {
            String dbName = session.getProfile().getDatabaseName();
            databases.add(dbName == null || dbName.isBlank() ? "main" : dbName);
            return databases;
        }
        Connection conn = session.borrowMetadataConnection();
        try {
            if (engine == DatabaseEngine.POSTGRESQL) {
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT datname FROM pg_database WHERE datistemplate = false ORDER BY datname")) {
                    while (rs.next()) {
                        databases.add(rs.getString(1));
                    }
                }
            } else {
                DatabaseMetaData meta = conn.getMetaData();
                try (ResultSet rs = meta.getCatalogs()) {
                    while (rs.next()) {
                        String cat = rs.getString("TABLE_CAT");
                        if (cat != null && !cat.isBlank()) {
                            databases.add(cat);
                        }
                    }
                }
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        if (databases.isEmpty() && session.getActiveDatabase() != null && !session.getActiveDatabase().isBlank()) {
            databases.add(session.getActiveDatabase());
        }
        return databases;
    }

    public List<String> getSchemas(ActiveConnectionSession session, String catalog) throws SQLException {
        List<String> schemas = new ArrayList<>();
        DatabaseEngine engine = session.getEngine();
        if (engine == DatabaseEngine.SQLITE) {
            schemas.add("main");
            return schemas;
        }
        if (engine == DatabaseEngine.MYSQL || engine == DatabaseEngine.MARIADB) {
            schemas.add(catalog != null && !catalog.isBlank() ? catalog : session.getActiveDatabase());
            return schemas;
        }
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getSchemas(catalog, null)) {
                while (rs.next()) {
                    String schema = rs.getString("TABLE_SCHEM");
                    if (schema != null && !isSystemSchema(engine, schema)) {
                        schemas.add(schema);
                    }
                }
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        if (schemas.isEmpty()) {
            schemas.add(session.getDialect().getDefaultSchema(session.getProfile()));
        }
        return schemas;
    }

    public List<DatabaseObject> getTables(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        return getTablesByType(session, catalog, schema, new String[]{"TABLE"}, DatabaseObjectType.TABLE);
    }

    public List<DatabaseObject> getViews(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        return getTablesByType(session, catalog, schema, new String[]{"VIEW"}, DatabaseObjectType.VIEW);
    }

    private List<DatabaseObject> getTablesByType(ActiveConnectionSession session, String catalog,
                                                 String schema, String[] types,
                                                 DatabaseObjectType objectType) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String effectiveCatalog = resolveCatalog(session, catalog);
            String effectiveSchema = resolveSchema(session, schema);
            try (ResultSet rs = meta.getTables(effectiveCatalog, effectiveSchema, "%", types)) {
                while (rs.next()) {
                    String name = rs.getString("TABLE_NAME");
                    if (name == null || name.startsWith("sqlite_")) {
                        continue;
                    }
                    DatabaseObject obj = new DatabaseObject(
                            session.getProfile().getId(),
                            rs.getString("TABLE_CAT"),
                            rs.getString("TABLE_SCHEM"),
                            name,
                            objectType
                    );
                    obj.setRemarks(rs.getString("REMARKS"));
                    obj.getProperties().put("Type", rs.getString("TABLE_TYPE"));
                    obj.getProperties().put("Schema", obj.getSchema() == null ? "" : obj.getSchema());
                    result.add(obj);
                }
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public TableMetadata inspectTable(ActiveConnectionSession session, String catalog,
                                      String schema, String tableName) throws SQLException {
        TableMetadata table = new TableMetadata();
        table.setCatalog(catalog);
        table.setSchema(schema);
        table.setName(tableName);

        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String effectiveCatalog = resolveCatalog(session, catalog);
            String effectiveSchema = resolveSchema(session, schema);

            Set<String> pkCols = new HashSet<>();
            try (ResultSet rs = meta.getPrimaryKeys(effectiveCatalog, effectiveSchema, tableName)) {
                while (rs.next()) {
                    pkCols.add(rs.getString("COLUMN_NAME"));
                }
            }

            Set<String> uniqueCols = new HashSet<>();
            Map<String, IndexMetadata> indexMap = new LinkedHashMap<>();
            try (ResultSet rs = meta.getIndexInfo(effectiveCatalog, effectiveSchema, tableName, false, false)) {
                while (rs.next()) {
                    String idxName = rs.getString("INDEX_NAME");
                    String colName = rs.getString("COLUMN_NAME");
                    if (idxName == null || colName == null) {
                        continue;
                    }
                    boolean nonUnique = rs.getBoolean("NON_UNIQUE");
                    IndexMetadata idx = indexMap.computeIfAbsent(idxName, k -> {
                        IndexMetadata im = new IndexMetadata();
                        im.setName(k);
                        im.setTableName(tableName);
                        im.setUnique(!nonUnique);
                        im.setType("INDEX");
                        return im;
                    });
                    idx.getColumns().add(colName);
                }
            } catch (SQLException e) {
                LOG.debug("Could not retrieve index info for {}: {}", tableName, e.getMessage());
            }
            for (IndexMetadata idx : indexMap.values()) {
                if (idx.isUnique() && idx.getColumns().size() == 1) {
                    uniqueCols.add(idx.getColumns().get(0));
                }
                table.getIndexes().add(idx);
            }

            try (ResultSet rs = meta.getColumns(effectiveCatalog, effectiveSchema, tableName, "%")) {
                while (rs.next()) {
                    ColumnMetadata col = new ColumnMetadata();
                    col.setName(rs.getString("COLUMN_NAME"));
                    col.setDataType(rs.getString("TYPE_NAME"));
                    col.setJdbcType(rs.getInt("DATA_TYPE"));
                    col.setColumnSize(rs.getInt("COLUMN_SIZE"));
                    col.setDecimalDigits(rs.getInt("DECIMAL_DIGITS"));
                    col.setNullable(rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls);
                    col.setDefaultValue(rs.getString("COLUMN_DEF"));
                    col.setRemarks(rs.getString("REMARKS"));
                    col.setOrdinalPosition(rs.getInt("ORDINAL_POSITION"));
                    col.setPrimaryKey(pkCols.contains(col.getName()));
                    col.setUnique(uniqueCols.contains(col.getName()));
                    try {
                        String autoInc = rs.getString("IS_AUTOINCREMENT");
                        col.setAutoIncrement("YES".equalsIgnoreCase(autoInc));
                    } catch (SQLException ignored) {
                    }
                    table.getColumns().add(col);
                }
            }

            try (ResultSet rs = meta.getImportedKeys(effectiveCatalog, effectiveSchema, tableName)) {
                while (rs.next()) {
                    ForeignKeyMetadata fk = new ForeignKeyMetadata();
                    fk.setName(rs.getString("FK_NAME"));
                    fk.setSourceSchema(rs.getString("FKTABLE_SCHEM"));
                    fk.setSourceTable(rs.getString("FKTABLE_NAME"));
                    fk.setSourceColumn(rs.getString("FKCOLUMN_NAME"));
                    fk.setTargetSchema(rs.getString("PKTABLE_SCHEM"));
                    fk.setTargetTable(rs.getString("PKTABLE_NAME"));
                    fk.setTargetColumn(rs.getString("PKCOLUMN_NAME"));
                    fk.setUpdateRule(decodeFkRule(rs.getShort("UPDATE_RULE")));
                    fk.setDeleteRule(decodeFkRule(rs.getShort("DELETE_RULE")));
                    table.getForeignKeys().add(fk);
                }
            } catch (SQLException e) {
                LOG.debug("Could not retrieve imported keys for {}: {}", tableName, e.getMessage());
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return table;
    }

    public List<DatabaseObject> getIndexes(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        List<DatabaseObject> tables = getTables(session, catalog, schema);
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String effectiveCatalog = resolveCatalog(session, catalog);
            String effectiveSchema = resolveSchema(session, schema);
            Set<String> seen = new HashSet<>();
            for (DatabaseObject t : tables) {
                try (ResultSet rs = meta.getIndexInfo(effectiveCatalog, effectiveSchema, t.getName(), false, false)) {
                    while (rs.next()) {
                        String idxName = rs.getString("INDEX_NAME");
                        if (idxName != null && !idxName.startsWith("sqlite_autoindex") && seen.add(t.getName() + "." + idxName)) {
                            DatabaseObject obj = new DatabaseObject(
                                    session.getProfile().getId(), catalog, schema, idxName, DatabaseObjectType.INDEX);
                            obj.getProperties().put("Table", t.getName());
                            obj.getProperties().put("Unique", String.valueOf(!rs.getBoolean("NON_UNIQUE")));
                            result.add(obj);
                        }
                    }
                } catch (SQLException ignored) {
                }
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public List<DatabaseObject> getFunctions(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        if (session.getEngine() == DatabaseEngine.SQLITE) {
            return result;
        }
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getFunctions(resolveCatalog(session, catalog), resolveSchema(session, schema), "%")) {
                while (rs.next()) {
                    String name = rs.getString("FUNCTION_NAME");
                    DatabaseObject obj = new DatabaseObject(
                            session.getProfile().getId(), catalog, schema, name, DatabaseObjectType.FUNCTION);
                    obj.setRemarks(rs.getString("REMARKS"));
                    result.add(obj);
                }
            } catch (SQLException e) {
                LOG.debug("getFunctions unsupported/failed: {}", e.getMessage());
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public List<DatabaseObject> getProcedures(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        if (session.getEngine() == DatabaseEngine.SQLITE) {
            return result;
        }
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getProcedures(resolveCatalog(session, catalog), resolveSchema(session, schema), "%")) {
                while (rs.next()) {
                    String name = rs.getString("PROCEDURE_NAME");
                    DatabaseObject obj = new DatabaseObject(
                            session.getProfile().getId(), catalog, schema, name, DatabaseObjectType.PROCEDURE);
                    obj.setRemarks(rs.getString("REMARKS"));
                    result.add(obj);
                }
            } catch (SQLException e) {
                LOG.debug("getProcedures unsupported/failed: {}", e.getMessage());
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public List<DatabaseObject> getTriggers(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        DatabaseEngine engine = session.getEngine();
        Connection conn = session.borrowMetadataConnection();
        try {
            String sql = switch (engine) {
                case SQLITE -> "SELECT name, tbl_name, sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name";
                case POSTGRESQL -> "SELECT trigger_name, event_object_table, action_timing || ' ' || event_manipulation FROM information_schema.triggers WHERE trigger_schema = ? ORDER BY trigger_name";
                case MYSQL, MARIADB -> "SELECT TRIGGER_NAME, EVENT_OBJECT_TABLE, CONCAT(ACTION_TIMING, ' ', EVENT_MANIPULATION) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = ? ORDER BY TRIGGER_NAME";
                case SQLSERVER -> "SELECT tr.name, OBJECT_NAME(tr.parent_id), '' FROM sys.triggers tr INNER JOIN sys.objects o ON tr.parent_id = o.object_id INNER JOIN sys.schemas s ON o.schema_id = s.schema_id WHERE s.name = ? ORDER BY tr.name";
            };
            if (engine == DatabaseEngine.SQLITE) {
                try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                    while (rs.next()) {
                        DatabaseObject obj = new DatabaseObject(
                                session.getProfile().getId(), catalog, schema, rs.getString(1), DatabaseObjectType.TRIGGER);
                        obj.getProperties().put("Table", rs.getString(2));
                        obj.getProperties().put("Definition", rs.getString(3));
                        result.add(obj);
                    }
                }
            } else {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    String s = schema != null && !schema.isBlank() ? schema : session.getDialect().getDefaultSchema(session.getProfile());
                    ps.setString(1, s);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            DatabaseObject obj = new DatabaseObject(
                                    session.getProfile().getId(), catalog, schema, rs.getString(1), DatabaseObjectType.TRIGGER);
                            obj.getProperties().put("Table", rs.getString(2));
                            obj.getProperties().put("Timing", rs.getString(3));
                            result.add(obj);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            LOG.debug("getTriggers failed for {}: {}", engine, e.getMessage());
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public List<DatabaseObject> getSequences(ActiveConnectionSession session, String catalog, String schema) throws SQLException {
        List<DatabaseObject> result = new ArrayList<>();
        DatabaseEngine engine = session.getEngine();
        if (!engine.isSupportsSequences()) {
            return result;
        }
        Connection conn = session.borrowMetadataConnection();
        try {
            String sql = engine == DatabaseEngine.POSTGRESQL
                    ? "SELECT sequence_name, data_type FROM information_schema.sequences WHERE sequence_schema = ? ORDER BY sequence_name"
                    : "SELECT sq.name, TYPE_NAME(sq.user_type_id) FROM sys.sequences sq INNER JOIN sys.schemas s ON sq.schema_id = s.schema_id WHERE s.name = ? ORDER BY sq.name";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                String s = schema != null && !schema.isBlank() ? schema : session.getDialect().getDefaultSchema(session.getProfile());
                ps.setString(1, s);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        DatabaseObject obj = new DatabaseObject(
                                session.getProfile().getId(), catalog, schema, rs.getString(1), DatabaseObjectType.SEQUENCE);
                        obj.getProperties().put("Data Type", rs.getString(2));
                        result.add(obj);
                    }
                }
            }
        } catch (SQLException e) {
            LOG.debug("getSequences failed: {}", e.getMessage());
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return result;
    }

    public String generateTableDdl(ActiveConnectionSession session, String catalog, String schema, String tableName)
            throws SQLException {
        if (session.getEngine() == DatabaseEngine.SQLITE) {
            Connection conn = session.borrowMetadataConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT sql FROM sqlite_master WHERE name = ? AND sql IS NOT NULL")) {
                ps.setString(1, tableName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString(1) + ";";
                    }
                }
            } finally {
                if (session.shouldCloseMetadataConnection(conn)) {
                    conn.close();
                }
            }
        }
        TableMetadata meta = inspectTable(session, catalog, schema, tableName);
        return session.getDialect().generateCreateTableSql(meta);
    }

    public Map<String, List<String>> loadAutocompleteDictionary(ActiveConnectionSession session,
                                                                String catalog, String schema) throws SQLException {
        Map<String, List<String>> tableColumns = new HashMap<>();
        List<DatabaseObject> tables = getTables(session, catalog, schema);
        tables.addAll(getViews(session, catalog, schema));
        Connection conn = session.borrowMetadataConnection();
        try {
            DatabaseMetaData meta = conn.getMetaData();
            String effectiveCatalog = resolveCatalog(session, catalog);
            String effectiveSchema = resolveSchema(session, schema);
            for (DatabaseObject table : tables) {
                List<String> cols = new ArrayList<>();
                try (ResultSet rs = meta.getColumns(effectiveCatalog, effectiveSchema, table.getName(), "%")) {
                    while (rs.next()) {
                        cols.add(rs.getString("COLUMN_NAME"));
                    }
                }
                tableColumns.put(table.getName(), cols);
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        return tableColumns;
    }

    private String resolveCatalog(ActiveConnectionSession session, String catalog) {
        if (session.getEngine() == DatabaseEngine.SQLITE) {
            return null;
        }
        if (catalog != null && !catalog.isBlank()) {
            return catalog;
        }
        return session.getActiveDatabase() != null && !session.getActiveDatabase().isBlank()
                ? session.getActiveDatabase() : null;
    }

    private String resolveSchema(ActiveConnectionSession session, String schema) {
        DatabaseEngine engine = session.getEngine();
        if (engine == DatabaseEngine.SQLITE || engine == DatabaseEngine.MYSQL || engine == DatabaseEngine.MARIADB) {
            return null;
        }
        if (schema != null && !schema.isBlank()) {
            return schema;
        }
        return session.getActiveSchema();
    }

    private boolean isSystemSchema(DatabaseEngine engine, String schema) {
        if (engine == DatabaseEngine.POSTGRESQL) {
            return schema.equals("pg_catalog") || schema.equals("information_schema")
                    || schema.startsWith("pg_toast") || schema.startsWith("pg_temp");
        }
        if (engine == DatabaseEngine.SQLSERVER) {
            return schema.equals("INFORMATION_SCHEMA") || schema.equals("sys")
                    || schema.startsWith("db_");
        }
        return false;
    }

    private String decodeFkRule(short rule) {
        return switch (rule) {
            case DatabaseMetaData.importedKeyCascade -> "CASCADE";
            case DatabaseMetaData.importedKeySetNull -> "SET NULL";
            case DatabaseMetaData.importedKeySetDefault -> "SET DEFAULT";
            case DatabaseMetaData.importedKeyRestrict -> "RESTRICT";
            default -> "NO ACTION";
        };
    }
}
