package com.dataforge.studio;

import com.dataforge.studio.backup.BackupRestoreService;
import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.SchemaDiffResult;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;
import com.dataforge.studio.service.DataForgeContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class SchemaComparisonAndBackupTest {

    @TempDir
    Path tempDir;

    @Test
    void comparesSchemasInspectsMetadataAndBacksUpSqlite() throws Exception {
        Path metaPath = tempDir.resolve("meta.db");
        Path srcDb = tempDir.resolve("src.db");
        Path tgtDb = tempDir.resolve("tgt.db");

        try (DataForgeContext ctx = new DataForgeContext(metaPath, new WindowsDpapiCredentialVault())) {
            ConnectionProfile srcP = new ConnectionProfile();
            srcP.setName("Source");
            srcP.setEngine(DatabaseEngine.SQLITE);
            srcP.setDatabaseName(srcDb.toString());
            srcP = ctx.getConnectionManager().saveProfile(srcP, "", true);

            ConnectionProfile tgtP = new ConnectionProfile();
            tgtP.setName("Target");
            tgtP.setEngine(DatabaseEngine.SQLITE);
            tgtP.setDatabaseName(tgtDb.toString());
            tgtP = ctx.getConnectionManager().saveProfile(tgtP, "", true);

            ActiveConnectionSession src = ctx.getConnectionManager().connect(srcP);
            ActiveConnectionSession tgt = ctx.getConnectionManager().connect(tgtP);

            ctx.getQueryExecutionService().executeSql(src, """
                    CREATE TABLE users (id INTEGER PRIMARY KEY, email TEXT NOT NULL, role TEXT);
                    CREATE TABLE orders (
                        id INTEGER PRIMARY KEY,
                        user_id INTEGER NOT NULL REFERENCES users(id),
                        amount NUMERIC
                    );
                    CREATE INDEX idx_orders_user ON orders(user_id);
                    """, 15, 100);

            ctx.getQueryExecutionService().executeSql(tgt, """
                    CREATE TABLE users (id INTEGER PRIMARY KEY, email TEXT NOT NULL);
                    """, 15, 100);

            // Inspect metadata including FK and Index
            TableMetadata ordersMeta = ctx.getMetadataService().inspectTable(src, null, "main", "orders");
            assertEquals(3, ordersMeta.getColumns().size());
            assertEquals(1, ordersMeta.getForeignKeys().size());
            assertEquals("users", ordersMeta.getForeignKeys().get(0).getTargetTable());
            assertTrue(ordersMeta.getIndexes().stream().anyMatch(i -> i.getName().equals("idx_orders_user")));

            // Compare source vs target
            SchemaDiffResult diff = ctx.getSchemaComparisonService().compare(src, null, "main", tgt, null, "main");
            assertTrue(diff.getFullMigrationScript().contains("CREATE TABLE \"orders\""));
            assertTrue(diff.getFullMigrationScript().contains("ADD COLUMN \"role\""));
            assertTrue(diff.getDifferences().stream().anyMatch(
                    d -> d.getObjectName().equals("orders") && d.getStatus() == SchemaDiffResult.DiffStatus.ONLY_IN_SOURCE));
            assertTrue(diff.getDifferences().stream().anyMatch(
                    d -> d.getObjectName().equals("role") && d.getStatus() == SchemaDiffResult.DiffStatus.ONLY_IN_SOURCE));

            // Backup SQLite database and verify
            Path backupFile = tempDir.resolve("src_backup.db");
            BackupRestoreService.BackupResult backupRes = ctx.getBackupRestoreService().backup(
                    src, backupFile, ctx.getSettings(), msg -> {});
            assertTrue(backupRes.success(), backupRes.message());
            assertTrue(Files.exists(backupFile));
            assertTrue(Files.size(backupFile) > 100);

            // Modify source, then restore from backup and verify original structure returns
            ctx.getQueryExecutionService().executeSql(src, "DROP TABLE orders;", 15, 100);
            assertEquals(1, ctx.getMetadataService().getTables(src, null, "main").size());

            BackupRestoreService.BackupResult restoreRes = ctx.getBackupRestoreService().restore(
                    src, backupFile, ctx.getSettings(), msg -> {});
            assertTrue(restoreRes.success(), restoreRes.message());
            ActiveConnectionSession reconnected = ctx.getConnectionManager().getSession(srcP.getId()).orElseThrow();
            assertEquals(2, ctx.getMetadataService().getTables(reconnected, null, "main").size());
        }
    }
}
