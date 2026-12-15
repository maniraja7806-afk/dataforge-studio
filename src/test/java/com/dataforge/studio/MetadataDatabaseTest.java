package com.dataforge.studio;

import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.model.ConnectionGroup;
import com.dataforge.studio.model.QueryHistoryEntry;
import com.dataforge.studio.model.QuerySnippet;
import com.dataforge.studio.model.SavedQuery;
import com.dataforge.studio.repository.MetadataDatabase;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;
import com.dataforge.studio.service.DataForgeContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MetadataDatabaseTest {

    @TempDir
    Path tempDir;

    @Test
    void initializesAllRequiredTablesAndSeedsDefaults() throws Exception {
        Path dbPath = tempDir.resolve("meta.db");
        MetadataDatabase db = new MetadataDatabase(dbPath);

        Set<String> expectedTables = Set.of(
                "connections", "connection_groups", "saved_queries", "query_history",
                "query_snippets", "favorites", "schema_diagrams", "application_settings",
                "export_history", "migration_history", "schema_migrations"
        );
        Set<String> actualTables = new HashSet<>();
        try (Connection conn = db.openConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
            while (rs.next()) {
                actualTables.add(rs.getString(1));
            }
        }
        assertTrue(actualTables.containsAll(expectedTables), "Missing metadata tables: " + actualTables);

        try (DataForgeContext ctx = new DataForgeContext(db, new WindowsDpapiCredentialVault())) {
            List<ConnectionGroup> groups = ctx.getConnectionRepository().findAllGroups();
            assertFalse(groups.isEmpty());

            List<QuerySnippet> snippets = ctx.getSnippetRepository().findAll();
            assertTrue(snippets.size() >= 5);

            SavedQuery sq = new SavedQuery();
            sq.setName("Active Users");
            sq.setSqlText("SELECT * FROM users WHERE active = 1;");
            SavedQuery saved = ctx.getSavedQueryRepository().save(sq);
            assertTrue(saved.getId() > 0);
            assertEquals(1, ctx.getSavedQueryRepository().findAll().size());

            AppSettings settings = ctx.getSettings();
            settings.setResultRowLimit(2500);
            settings.setQueryTimeoutSeconds(45);
            ctx.updateSettings(settings);
            assertEquals(2500, ctx.getSettingsRepository().load().getResultRowLimit());
            assertEquals(45, ctx.getSettingsRepository().load().getQueryTimeoutSeconds());

            QueryHistoryEntry hist = new QueryHistoryEntry();
            hist.setConnectionName("LocalTest");
            hist.setSqlText("CREATE USER bob IDENTIFIED BY 'SuperSecret123';");
            hist.setQueryType("CREATE");
            hist.setSuccess(true);
            QueryHistoryEntry recorded = ctx.getQueryHistoryRepository().record(hist);
            assertFalse(recorded.getSqlText().contains("SuperSecret123"), "History must mask literal SQL passwords");
        }
    }
}
