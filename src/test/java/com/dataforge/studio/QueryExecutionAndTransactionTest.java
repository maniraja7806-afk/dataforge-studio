package com.dataforge.studio;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.ExplainPlanResult;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;
import com.dataforge.studio.service.DataForgeContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class QueryExecutionAndTransactionTest {

    @TempDir
    Path tempDir;

    @Test
    void executesQueriesPreparedStatementsTransactionsAndExplainPlans() throws Exception {
        Path metaPath = tempDir.resolve("meta.db");
        Path targetDb = tempDir.resolve("work.db");

        try (DataForgeContext ctx = new DataForgeContext(metaPath, new WindowsDpapiCredentialVault())) {
            ConnectionProfile p = new ConnectionProfile();
            p.setName("WorkDB");
            p.setEngine(DatabaseEngine.SQLITE);
            p.setDatabaseName(targetDb.toString());
            p = ctx.getConnectionManager().saveProfile(p, "", true);
            ActiveConnectionSession session = ctx.getConnectionManager().connect(p);

            QueryExecutionResult ddl = ctx.getQueryExecutionService().executeSql(session, """
                    CREATE TABLE accounts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        owner TEXT NOT NULL,
                        balance NUMERIC NOT NULL
                    );
                    """, 15, 100);
            assertTrue(ddl.isSuccess());

            // Prepared insert
            int inserted = ctx.getQueryExecutionService().executePreparedUpdate(
                    session,
                    "INSERT INTO accounts(owner, balance) VALUES (?, ?)",
                    List.of("Alice", 500));
            assertEquals(1, inserted);

            // Transaction commit test
            session.beginTransaction();
            assertTrue(session.isInTransaction());
            ctx.getQueryExecutionService().executePreparedUpdate(
                    session,
                    "UPDATE accounts SET balance = ? WHERE owner = ?",
                    List.of(750, "Alice"));
            assertTrue(session.hasPendingChanges());
            session.commit();
            assertFalse(session.hasPendingChanges());

            // Transaction rollback test
            ctx.getQueryExecutionService().executePreparedUpdate(
                    session,
                    "UPDATE accounts SET balance = ? WHERE owner = ?",
                    List.of(9999, "Alice"));
            assertTrue(session.hasPendingChanges());
            session.rollback();
            assertFalse(session.hasPendingChanges());

            session.setAutoCommit(true);

            QueryExecutionResult selectRes = ctx.getQueryExecutionService().executeSql(
                    session, "SELECT id, owner, balance FROM accounts;", 15, 100);
            assertTrue(selectRes.isSuccess());
            assertEquals(1, selectRes.getResultGrids().size());
            assertEquals(1, selectRes.getResultGrids().get(0).getRows().size());
            assertEquals(750, ((Number) selectRes.getResultGrids().get(0).getRows().get(0).get(2)).intValue());

            // Inline single-cell update
            Object pkId = selectRes.getResultGrids().get(0).getRows().get(0).get(0);
            ctx.getQueryExecutionService().updateSingleCell(
                    session, "main", "accounts", "owner", "Alice Smith", Map.of("id", pkId));

            var verify = ctx.getQueryExecutionService().executePreparedQuery(
                    session, "SELECT owner FROM accounts WHERE id = ?", List.of(pkId), 10);
            assertEquals("Alice Smith", verify.getRows().get(0).get(0));

            // EXPLAIN plan test
            ExplainPlanResult explain = ctx.getQueryExecutionService().explainQuery(
                    session, "SELECT * FROM accounts WHERE id = 1");
            assertTrue(explain.isSupported());
            assertFalse(explain.getPlanLines().isEmpty());

            // Invalid SQL handling + timeout test
            QueryExecutionResult badSql = ctx.getQueryExecutionService().executeSql(
                    session, "SELECT * FROM non_existent_table;", 2, 100);
            assertFalse(badSql.isSuccess());
            assertNotNull(badSql.getErrorMessage());
        }
    }
}
