package com.dataforge.studio;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.database.connection.ConnectionManager;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.repository.MetadataDatabase;
import com.dataforge.studio.security.CredentialMasker;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;
import com.dataforge.studio.service.DataForgeContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionAndSecurityTest {

    @TempDir
    Path tempDir;

    @Test
    void protectsCredentialsWithWindowsDpapiAndNeverPersistsPlaintext() throws Exception {
        WindowsDpapiCredentialVault vault = new WindowsDpapiCredentialVault();
        String secret = "P@ssw0rd!ForTesting99";
        String protectedVal = vault.protect(secret);
        assertNotEquals(secret, protectedVal);
        assertTrue(protectedVal.startsWith("DPAPI:"));
        assertEquals(secret, vault.unprotect(protectedVal));

        Path metaPath = tempDir.resolve("meta.db");
        Path targetDb = tempDir.resolve("target.db");
        MetadataDatabase metaDb = new MetadataDatabase(metaPath);

        try (DataForgeContext ctx = new DataForgeContext(metaDb, vault)) {
            ConnectionProfile p = new ConnectionProfile();
            p.setName("AppTest");
            p.setEngine(DatabaseEngine.SQLITE);
            p.setDatabaseName(targetDb.toString());
            p.setUsername("admin");
            ConnectionProfile saved = ctx.getConnectionManager().saveProfile(p, secret, true);

            try (Connection c = metaDb.openConnection();
                 PreparedStatement ps = c.prepareStatement("SELECT encrypted_password FROM connections WHERE id = ?")) {
                ps.setLong(1, saved.getId());
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    String stored = rs.getString(1);
                    assertNotEquals(secret, stored);
                    assertFalse(stored.contains(secret));
                    assertTrue(stored.startsWith("DPAPI:"));
                }
            }

            // Export without credentials
            Path exportFile = tempDir.resolve("profiles.json");
            ctx.getConnectionManager().exportProfilesWithoutCredentials(List.of(saved), exportFile);
            String json = Files.readString(exportFile);
            assertFalse(json.contains(secret));
            assertFalse(json.contains("DPAPI:"));
        }
    }

    @Test
    void validatesConnectionProfilesAndHandlesConnectDisconnect() throws Exception {
        Path metaPath = tempDir.resolve("meta2.db");
        Path sampleDb = tempDir.resolve("sample.db");
        try (DataForgeContext ctx = new DataForgeContext(metaPath, new WindowsDpapiCredentialVault())) {
            ConnectionProfile invalid = new ConnectionProfile();
            invalid.setEngine(DatabaseEngine.POSTGRESQL);
            invalid.setName("");
            invalid.setHost("");
            invalid.setPort(0);
            List<String> errors = ctx.getConnectionManager().validateProfile(invalid);
            assertTrue(errors.size() >= 3);

            ConnectionProfile sqlite = new ConnectionProfile();
            sqlite.setName("TempSQLite");
            sqlite.setEngine(DatabaseEngine.SQLITE);
            sqlite.setDatabaseName(sampleDb.toString());
            sqlite = ctx.getConnectionManager().saveProfile(sqlite, "", true);

            ConnectionManager.ConnectionTestResult testRes = ctx.getConnectionManager().testConnection(sqlite, null);
            assertTrue(testRes.success(), "Test connection failed: " + testRes.message());
            assertTrue(testRes.serverVersion().toLowerCase().contains("sqlite"));

            ActiveConnectionSession session = ctx.getConnectionManager().connect(sqlite);
            assertTrue(session.isConnected());
            assertEquals(ConnectionProfile.Status.CONNECTED, sqlite.getStatus());

            ctx.getConnectionManager().disconnect(sqlite.getId());
            assertFalse(session.isConnected());
            assertEquals(ConnectionProfile.Status.DISCONNECTED, sqlite.getStatus());
            assertTrue(ctx.getConnectionManager().getSession(sqlite.getId()).isEmpty());
        }
    }

    @Test
    void masksPasswordsInJdbcUrls() {
        String masked = CredentialMasker.maskJdbcUrl("jdbc:postgresql://user:TopSecret99@localhost:5432/mydb?password=abc");
        assertFalse(masked.contains("TopSecret99"));
        assertFalse(masked.contains("=abc"));
        assertTrue(masked.contains("****"));
    }
}
