package com.dataforge.studio.migration;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.database.dialect.SqlDialect;
import com.dataforge.studio.database.metadata.MetadataService;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.ForeignKeyMetadata;
import com.dataforge.studio.model.IndexMetadata;
import com.dataforge.studio.model.SchemaDiffResult;
import com.dataforge.studio.model.SchemaDiffResult.DiffStatus;
import com.dataforge.studio.model.SchemaDiffResult.ItemDiff;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.repository.AuditHistoryRepository;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Compares two live database schemas (tables, columns, primary keys, foreign keys, indexes, views)
 * and generates reviewable migration SQL without auto-executing it.
 */
public class SchemaComparisonService {

    private final MetadataService metadataService;
    private final AuditHistoryRepository auditRepository;

    public SchemaComparisonService(MetadataService metadataService, AuditHistoryRepository auditRepository) {
        this.metadataService = metadataService;
        this.auditRepository = auditRepository;
    }

    public SchemaDiffResult compare(ActiveConnectionSession sourceSession,
                                    String sourceCatalog,
                                    String sourceSchema,
                                    ActiveConnectionSession targetSession,
                                    String targetCatalog,
                                    String targetSchema) throws SQLException {
        SchemaDiffResult result = new SchemaDiffResult();
        result.setSourceLabel(sourceSession.getProfile().getName() + " (" + safeSchema(sourceSchema) + ")");
        result.setTargetLabel(targetSession.getProfile().getName() + " (" + safeSchema(targetSchema) + ")");

        List<DatabaseObject> srcTables = metadataService.getTables(sourceSession, sourceCatalog, sourceSchema);
        List<DatabaseObject> tgtTables = metadataService.getTables(targetSession, targetCatalog, targetSchema);

        Map<String, TableMetadata> srcMap = new LinkedHashMap<>();
        for (DatabaseObject t : srcTables) {
            srcMap.put(t.getName(), metadataService.inspectTable(sourceSession, sourceCatalog, sourceSchema, t.getName()));
        }
        Map<String, TableMetadata> tgtMap = new LinkedHashMap<>();
        for (DatabaseObject t : tgtTables) {
            tgtMap.put(t.getName(), metadataService.inspectTable(targetSession, targetCatalog, targetSchema, t.getName()));
        }

        SqlDialect targetDialect = targetSession.getDialect();
        StringBuilder migrationScript = new StringBuilder();
        migrationScript.append("-- DataForge Studio Migration SQL (Review before executing)\n");
        migrationScript.append("-- Source: ").append(result.getSourceLabel()).append("\n");
        migrationScript.append("-- Target: ").append(result.getTargetLabel()).append("\n\n");

        Set<String> allTableNames = new LinkedHashSet<>();
        allTableNames.addAll(srcMap.keySet());
        allTableNames.addAll(tgtMap.keySet());

        for (String tableName : allTableNames) {
            TableMetadata src = srcMap.get(tableName);
            TableMetadata tgt = tgtMap.get(tableName);

            if (src != null && tgt == null) {
                TableMetadata copyForTarget = cloneWithTargetSchema(src, targetSchema);
                String ddl = targetDialect.generateCreateTableSql(copyForTarget);
                result.getDifferences().add(new ItemDiff(
                        "TABLE", tableName, "", DiffStatus.ONLY_IN_SOURCE,
                        src.getColumns().size() + " column(s)", "Missing", ddl));
                migrationScript.append(ddl).append("\n\n");
            } else if (src == null && tgt != null) {
                String dropComment = "-- Target-only table (review before dropping):\n-- "
                        + targetDialect.generateDropTableSql(targetSchema, tableName);
                result.getDifferences().add(new ItemDiff(
                        "TABLE", tableName, "", DiffStatus.ONLY_IN_TARGET,
                        "Missing", tgt.getColumns().size() + " column(s)", dropComment));
                migrationScript.append(dropComment).append("\n\n");
            } else if (src != null) {
                compareTableDetails(tableName, src, tgt, targetSchema, targetDialect, result, migrationScript);
            }
        }

        // Compare views
        Set<String> srcViews = metadataService.getViews(sourceSession, sourceCatalog, sourceSchema)
                .stream().map(DatabaseObject::getName).collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> tgtViews = metadataService.getViews(targetSession, targetCatalog, targetSchema)
                .stream().map(DatabaseObject::getName).collect(Collectors.toCollection(LinkedHashSet::new));
        for (String v : srcViews) {
            if (!tgtViews.contains(v)) {
                result.getDifferences().add(new ItemDiff(
                        "VIEW", v, "", DiffStatus.ONLY_IN_SOURCE, "Present", "Missing",
                        "-- Create view " + v + " manually from source definition."));
            } else {
                result.getDifferences().add(new ItemDiff(
                        "VIEW", v, "", DiffStatus.IDENTICAL, "Present", "Present", ""));
            }
        }
        for (String v : tgtViews) {
            if (!srcViews.contains(v)) {
                result.getDifferences().add(new ItemDiff(
                        "VIEW", v, "", DiffStatus.ONLY_IN_TARGET, "Missing", "Present",
                        "-- DROP VIEW IF EXISTS " + targetDialect.qualifyTable(targetSchema, v) + ";"));
            }
        }

        result.setFullMigrationScript(migrationScript.toString());
        if (auditRepository != null) {
            auditRepository.recordMigration(
                    result.getSourceLabel(), result.getTargetLabel(),
                    result.getFullMigrationScript(), false, "GENERATED");
        }
        return result;
    }

    private void compareTableDetails(String tableName,
                                     TableMetadata src,
                                     TableMetadata tgt,
                                     String targetSchema,
                                     SqlDialect targetDialect,
                                     SchemaDiffResult result,
                                     StringBuilder migrationScript) {
        Map<String, ColumnMetadata> srcCols = new LinkedHashMap<>();
        src.getColumns().forEach(c -> srcCols.put(c.getName(), c));
        Map<String, ColumnMetadata> tgtCols = new LinkedHashMap<>();
        tgt.getColumns().forEach(c -> tgtCols.put(c.getName(), c));

        boolean tableDiffers = false;

        for (ColumnMetadata sCol : src.getColumns()) {
            ColumnMetadata tCol = tgtCols.get(sCol.getName());
            if (tCol == null) {
                tableDiffers = true;
                String addSql = targetDialect.generateAddColumnSql(targetSchema, tableName, sCol);
                result.getDifferences().add(new ItemDiff(
                        "COLUMN", sCol.getName(), tableName, DiffStatus.ONLY_IN_SOURCE,
                        describeCol(sCol), "Missing", addSql));
                migrationScript.append(addSql).append("\n");
            } else {
                String sDesc = describeCol(sCol);
                String tDesc = describeCol(tCol);
                if (!sDesc.equalsIgnoreCase(tDesc)) {
                    tableDiffers = true;
                    String alterNote = "-- Column differs on " + tableName + "." + sCol.getName()
                            + " (Source: " + sDesc + " vs Target: " + tDesc + ")";
                    result.getDifferences().add(new ItemDiff(
                            "COLUMN", sCol.getName(), tableName, DiffStatus.MODIFIED,
                            sDesc, tDesc, alterNote));
                    migrationScript.append(alterNote).append("\n");
                }
            }
        }

        for (ColumnMetadata tCol : tgt.getColumns()) {
            if (!srcCols.containsKey(tCol.getName())) {
                tableDiffers = true;
                String dropCol = "-- " + targetDialect.generateDropColumnSql(targetSchema, tableName, tCol.getName());
                result.getDifferences().add(new ItemDiff(
                        "COLUMN", tCol.getName(), tableName, DiffStatus.ONLY_IN_TARGET,
                        "Missing", describeCol(tCol), dropCol));
                migrationScript.append(dropCol).append("\n");
            }
        }

        // Primary keys
        List<String> srcPks = src.getPrimaryKeyColumns();
        List<String> tgtPks = tgt.getPrimaryKeyColumns();
        if (!srcPks.equals(tgtPks)) {
            tableDiffers = true;
            result.getDifferences().add(new ItemDiff(
                    "PRIMARY_KEY", tableName + "_pk", tableName, DiffStatus.MODIFIED,
                    String.join(", ", srcPks), String.join(", ", tgtPks),
                    "-- Primary key difference on " + tableName));
        }

        // Foreign keys
        Set<String> srcFks = src.getForeignKeys().stream().map(this::fkSignature).collect(Collectors.toSet());
        Set<String> tgtFks = tgt.getForeignKeys().stream().map(this::fkSignature).collect(Collectors.toSet());
        for (ForeignKeyMetadata fk : src.getForeignKeys()) {
            String sig = fkSignature(fk);
            if (!tgtFks.contains(sig)) {
                tableDiffers = true;
                String fkSql = "ALTER TABLE " + targetDialect.qualifyTable(targetSchema, tableName)
                        + " ADD FOREIGN KEY (" + targetDialect.getEngine().quoteIdentifier(fk.getSourceColumn()) + ")"
                        + " REFERENCES " + targetDialect.qualifyTable(targetSchema, fk.getTargetTable())
                        + " (" + targetDialect.getEngine().quoteIdentifier(fk.getTargetColumn()) + ");";
                result.getDifferences().add(new ItemDiff(
                        "FOREIGN_KEY", fk.getName() == null ? sig : fk.getName(), tableName,
                        DiffStatus.ONLY_IN_SOURCE, sig, "Missing", fkSql));
                migrationScript.append(fkSql).append("\n");
            }
        }

        // Indexes
        Map<String, IndexMetadata> srcIdx = new LinkedHashMap<>();
        src.getIndexes().forEach(i -> srcIdx.put(i.getName(), i));
        Map<String, IndexMetadata> tgtIdx = new LinkedHashMap<>();
        tgt.getIndexes().forEach(i -> tgtIdx.put(i.getName(), i));
        for (IndexMetadata idx : src.getIndexes()) {
            if (idx.getName().startsWith("sqlite_autoindex") || idx.getName().equalsIgnoreCase("PRIMARY")) {
                continue;
            }
            if (!tgtIdx.containsKey(idx.getName())) {
                tableDiffers = true;
                String cols = idx.getColumns().stream()
                        .map(targetDialect.getEngine()::quoteIdentifier)
                        .collect(Collectors.joining(", "));
                String createIdx = "CREATE " + (idx.isUnique() ? "UNIQUE " : "") + "INDEX "
                        + targetDialect.getEngine().quoteIdentifier(idx.getName())
                        + " ON " + targetDialect.qualifyTable(targetSchema, tableName) + " (" + cols + ");";
                result.getDifferences().add(new ItemDiff(
                        "INDEX", idx.getName(), tableName, DiffStatus.ONLY_IN_SOURCE,
                        String.join(", ", idx.getColumns()), "Missing", createIdx));
                migrationScript.append(createIdx).append("\n");
            }
        }

        if (!tableDiffers) {
            result.getDifferences().add(new ItemDiff(
                    "TABLE", tableName, "", DiffStatus.IDENTICAL,
                    src.getColumns().size() + " col(s)", tgt.getColumns().size() + " col(s)", ""));
        }
    }

    private TableMetadata cloneWithTargetSchema(TableMetadata src, String targetSchema) {
        TableMetadata copy = new TableMetadata();
        copy.setSchema(targetSchema);
        copy.setName(src.getName());
        copy.getColumns().addAll(src.getColumns());
        copy.getForeignKeys().addAll(src.getForeignKeys());
        copy.getConstraints().addAll(src.getConstraints());
        return copy;
    }

    private String describeCol(ColumnMetadata c) {
        return c.getFormattedType() + (c.isNullable() ? " NULL" : " NOT NULL")
                + (c.isPrimaryKey() ? " PK" : "");
    }

    private String fkSignature(ForeignKeyMetadata fk) {
        return fk.getSourceColumn() + " -> " + fk.getTargetTable() + "(" + fk.getTargetColumn() + ")";
    }

    private String safeSchema(String s) {
        return (s == null || s.isBlank()) ? "default" : s;
    }
}
