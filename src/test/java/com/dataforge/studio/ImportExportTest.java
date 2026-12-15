package com.dataforge.studio;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.importer.DataImportService;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;
import com.dataforge.studio.service.DataForgeContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ImportExportTest {

    @TempDir
    Path tempDir;

    @Test
    void importsAndExportsCsvJsonAndSqlInserts() throws Exception {
        Path metaPath = tempDir.resolve("meta.db");
        Path targetDb = tempDir.resolve("io.db");

        try (DataForgeContext ctx = new DataForgeContext(metaPath, new WindowsDpapiCredentialVault())) {
            ConnectionProfile p = new ConnectionProfile();
            p.setName("IO-Test");
            p.setEngine(DatabaseEngine.SQLITE);
            p.setDatabaseName(targetDb.toString());
            p = ctx.getConnectionManager().saveProfile(p, "", true);
            ActiveConnectionSession session = ctx.getConnectionManager().connect(p);

            ctx.getQueryExecutionService().executeSql(session, """
                    CREATE TABLE products (
                        id INTEGER PRIMARY KEY,
                        sku TEXT NOT NULL,
                        note TEXT
                    );
                    """, 15, 100);

            // CSV Import with preview, mapping, and null marker
            Path csvFile = tempDir.resolve("products.csv");
            Files.writeString(csvFile, "prod_id,prod_sku,prod_note\n1,SKU-100,Fast\n2,SKU-200,NULL\n", StandardCharsets.UTF_8);

            DataImportService.ImportPreview csvPreview = ctx.getDataImportService().previewCsv(
                    csvFile, ',', true, StandardCharsets.UTF_8, 10);
            assertEquals(3, csvPreview.sourceColumns().size());
            assertEquals(2, csvPreview.estimatedRows());

            DataImportService.ImportReport csvReport = ctx.getDataImportService().importCsv(
                    session, csvFile, "main", "products", ',', true, StandardCharsets.UTF_8,
                    "NULL", Map.of("prod_id", "id", "prod_sku", "sku", "prod_note", "note"),
                    50, true);
            assertEquals(2, csvReport.insertedRows());
            assertEquals(0, csvReport.failedRows());

            // JSON Import
            Path jsonFile = tempDir.resolve("more_products.json");
            Files.writeString(jsonFile, """
                    [
                      {"id": 3, "sku": "SKU-300", "note": "Compact"},
                      {"id": 4, "sku": "SKU-400", "note": null}
                    ]
                    """, StandardCharsets.UTF_8);

            DataImportService.ImportPreview jsonPreview = ctx.getDataImportService().previewJson(jsonFile, 10);
            assertEquals(2, jsonPreview.estimatedRows());

            DataImportService.ImportReport jsonReport = ctx.getDataImportService().importJson(
                    session, jsonFile, "main", "products",
                    Map.of("id", "id", "sku", "sku", "note", "note"), 50, true);
            assertEquals(2, jsonReport.insertedRows());

            // Verify 4 rows in DB and null handling
            QueryExecutionResult res = ctx.getQueryExecutionService().executeSql(
                    session, "SELECT id, sku, note FROM products ORDER BY id", 15, 100);
            assertEquals(4, res.getResultGrids().get(0).getRows().size());
            assertNull(res.getResultGrids().get(0).getRows().get(1).get(2));

            // Export CSV, JSON, SQL
            Path outCsv = tempDir.resolve("out.csv");
            Path outJson = tempDir.resolve("out.json");
            Path outSql = tempDir.resolve("out.sql");
            long csvCount = ctx.getDataExportService().streamTableToCsv(session, "main", "products", outCsv, ',', "");
            long jsonCount = ctx.getDataExportService().streamTableToJson(session, "main", "products", outJson);
            long sqlCount = ctx.getDataExportService().exportGridToSqlInserts(
                    res.getResultGrids().get(0), "products", DatabaseEngine.SQLITE, outSql, p.getId());

            assertEquals(4, csvCount);
            assertEquals(4, jsonCount);
            assertEquals(4, sqlCount);
            assertTrue(Files.readString(outCsv).contains("SKU-300"));
            assertTrue(Files.readString(outJson).contains("SKU-400"));
            assertTrue(Files.readString(outSql).contains("INSERT INTO \"products\""));
        }
    }
}
