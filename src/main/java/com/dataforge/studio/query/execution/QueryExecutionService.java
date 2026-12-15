package com.dataforge.studio.query.execution;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.ExplainPlanResult;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.model.QueryHistoryEntry;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import com.dataforge.studio.repository.QueryHistoryRepository;
import com.dataforge.studio.security.CredentialMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Executes real JDBC queries and scripts on active sessions, supports cancellation,
 * timeouts, multiple result sets, EXPLAIN plans, parameterized updates, and history logging.
 */
public class QueryExecutionService {

    private static final Logger LOG = LoggerFactory.getLogger(QueryExecutionService.class);

    private final SqlAnalysisService analysisService;
    private final QueryHistoryRepository historyRepository;

    public QueryExecutionService(SqlAnalysisService analysisService, QueryHistoryRepository historyRepository) {
        this.analysisService = analysisService;
        this.historyRepository = historyRepository;
    }

    public QueryExecutionResult executeSql(ActiveConnectionSession session,
                                           String sql,
                                           int timeoutSeconds,
                                           int maxRows) {
        QueryExecutionResult overall = new QueryExecutionResult();
        overall.setSqlText(sql);

        List<String> statements = analysisService.splitStatements(sql);
        if (statements.isEmpty()) {
            overall.setSuccess(false);
            overall.setErrorMessage("No executable SQL statements found.");
            return overall;
        }

        long startNs = System.nanoTime();
        String firstType = analysisService.inspect(statements.get(0)).queryType();
        overall.setQueryType(statements.size() > 1 ? "SCRIPT (" + statements.size() + ")" : firstType);

        Connection conn = session.getSessionConnection();
        try {
            for (int idx = 0; idx < statements.size(); idx++) {
                String stmtSql = statements.get(idx);
                SqlAnalysisService.SqlInspection inspection = analysisService.inspect(stmtSql);
                if (statements.size() == 1 && inspection.referencedTables().size() == 1
                        && "SELECT".equals(inspection.queryType())) {
                    overall.setSourceTableName(inspection.referencedTables().get(0));
                    overall.setSourceSchemaName(session.getActiveSchema());
                }

                try (Statement stmt = conn.createStatement()) {
                    if (timeoutSeconds > 0) {
                        stmt.setQueryTimeout(timeoutSeconds);
                    }
                    if (maxRows > 0) {
                        stmt.setMaxRows(maxRows + 1);
                    }
                    session.setRunningStatement(stmt);
                    try {
                        boolean hasResultSet = stmt.execute(stmtSql);
                        boolean loop = true;
                        while (loop) {
                            if (hasResultSet) {
                                try (ResultSet rs = stmt.getResultSet()) {
                                    QueryExecutionResult.ResultGrid grid = readResultSet(rs, maxRows);
                                    overall.getResultGrids().add(grid);
                                    overall.getMessages().add(String.format(
                                            "Statement %d (%s): %d row(s) returned%s.",
                                            idx + 1, inspection.queryType(), grid.getRows().size(),
                                            grid.isTruncated() ? " (limit reached)" : ""));
                                }
                            } else {
                                int updateCount = stmt.getUpdateCount();
                                if (updateCount == -1) {
                                    loop = false;
                                } else {
                                    overall.setTotalRowsAffected(overall.getTotalRowsAffected() + updateCount);
                                    session.markPendingChanges();
                                    overall.getMessages().add(String.format(
                                            "Statement %d (%s): %d row(s) affected.",
                                            idx + 1, inspection.queryType(), updateCount));
                                }
                            }
                            if (loop) {
                                hasResultSet = stmt.getMoreResults();
                                if (!hasResultSet && stmt.getUpdateCount() == -1) {
                                    loop = false;
                                }
                            }
                        }
                    } finally {
                        session.clearRunningStatement(stmt);
                    }
                }
            }
            overall.setSuccess(true);
        } catch (SQLException e) {
            overall.setSuccess(false);
            overall.setErrorMessage(CredentialMasker.maskJdbcUrl(e.getMessage()));
            overall.setSqlState(e.getSQLState());
            overall.setErrorCode(e.getErrorCode());
            overall.getMessages().add("ERROR [" + e.getSQLState() + "]: " + overall.getErrorMessage());
            LOG.warn("Query execution failed on '{}': {}", session.getProfile().getName(), overall.getErrorMessage());
        } finally {
            long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
            overall.setDurationMs(durationMs);
            recordHistory(session, sql, overall);
        }
        return overall;
    }

    public QueryExecutionResult.ResultGrid executePreparedQuery(ActiveConnectionSession session,
                                                                String sql,
                                                                List<Object> params,
                                                                int maxRows) throws SQLException {
        Connection conn = session.getSessionConnection();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (maxRows > 0) {
                ps.setMaxRows(maxRows + 1);
            }
            if (params != null) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
            }
            try (ResultSet rs = ps.executeQuery()) {
                return readResultSet(rs, maxRows);
            }
        }
    }

    public int executePreparedUpdate(ActiveConnectionSession session,
                                     String sql,
                                     List<Object> params) throws SQLException {
        Connection conn = session.getSessionConnection();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (params != null) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
            }
            int count = ps.executeUpdate();
            session.markPendingChanges();
            return count;
        }
    }

    public void updateSingleCell(ActiveConnectionSession session,
                                 String schema,
                                 String tableName,
                                 String targetColumn,
                                 Object newValue,
                                 Map<String, Object> primaryKeyValues) throws SQLException {
        if (primaryKeyValues == null || primaryKeyValues.isEmpty()) {
            throw new SQLException("Cannot safely update row without primary key columns.");
        }
        String qualified = session.getDialect().qualifyTable(schema, tableName);
        String quotedTarget = session.getEngine().quoteIdentifier(targetColumn);

        StringBuilder where = new StringBuilder();
        List<Object> params = new ArrayList<>();
        params.add(newValue);

        int idx = 0;
        for (Map.Entry<String, Object> pk : primaryKeyValues.entrySet()) {
            if (idx++ > 0) where.append(" AND ");
            String quotedPk = session.getEngine().quoteIdentifier(pk.getKey());
            if (pk.getValue() == null) {
                where.append(quotedPk).append(" IS NULL");
            } else {
                where.append(quotedPk).append(" = ?");
                params.add(pk.getValue());
            }
        }

        String sql = "UPDATE " + qualified + " SET " + quotedTarget + " = ? WHERE " + where;
        Connection conn = session.getSessionConnection();
        boolean prevAutoCommit = conn.getAutoCommit();
        if (prevAutoCommit) {
            conn.setAutoCommit(false);
        }
        try {
            int affected = executePreparedUpdate(session, sql, params);
            if (affected != 1) {
                if (prevAutoCommit) {
                    conn.rollback();
                }
                throw new SQLException("Expected 1 updated row, but statement matched " + affected + " row(s). Rolled back.");
            }
            if (prevAutoCommit) {
                conn.commit();
            }
        } catch (SQLException e) {
            if (prevAutoCommit) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (prevAutoCommit) {
                conn.setAutoCommit(true);
            }
        }
    }

    public ExplainPlanResult explainQuery(ActiveConnectionSession session, String sql) {
        ExplainPlanResult result = new ExplainPlanResult();
        SqlAnalysisService.SqlInspection inspection = analysisService.inspect(sql);
        result.setQueryType(inspection.queryType());
        result.getReferencedTables().addAll(inspection.referencedTables());
        result.setMaskedParametersSummary(CredentialMasker.maskSqlCredentials(sql));

        String explainSql = session.getDialect().buildExplainSql(sql);
        result.setExplainSql(explainSql);
        long startNs = System.nanoTime();

        Connection conn = session.getSessionConnection();
        try {
            if (session.getEngine() == DatabaseEngine.SQLSERVER) {
                try (Statement st = conn.createStatement()) {
                    st.execute("SET SHOWPLAN_TEXT ON");
                    try (ResultSet rs = st.executeQuery(sql)) {
                        while (rs.next()) {
                            result.getPlanLines().add(rs.getString(1));
                        }
                    } finally {
                        st.execute("SET SHOWPLAN_TEXT OFF");
                    }
                }
            } else {
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery(explainSql)) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int cols = meta.getColumnCount();
                    while (rs.next()) {
                        StringBuilder line = new StringBuilder();
                        for (int c = 1; c <= cols; c++) {
                            if (c > 1) line.append(" | ");
                            String colLabel = meta.getColumnLabel(c);
                            String val = rs.getString(c);
                            line.append(cols == 1 ? (val == null ? "" : val) : (colLabel + ": " + val));
                        }
                        result.getPlanLines().add(line.toString());
                    }
                }
            }
            result.setSupported(true);
            result.setRawPlanText(String.join("\n", result.getPlanLines()));
        } catch (SQLException e) {
            result.setSupported(false);
            result.setWarningMessage("EXPLAIN failed or is unsupported for this statement: " + e.getMessage());
        } finally {
            result.setExplainDurationMs((System.nanoTime() - startNs) / 1_000_000L);
        }
        return result;
    }

    private QueryExecutionResult.ResultGrid readResultSet(ResultSet rs, int maxRows) throws SQLException {
        QueryExecutionResult.ResultGrid grid = new QueryExecutionResult.ResultGrid();
        ResultSetMetaData meta = rs.getMetaData();
        int colCount = meta.getColumnCount();
        for (int i = 1; i <= colCount; i++) {
            String label = meta.getColumnLabel(i);
            grid.getColumnNames().add(label != null && !label.isBlank() ? label : meta.getColumnName(i));
            grid.getColumnTypes().add(meta.getColumnTypeName(i));
            grid.getColumnTableNames().add(meta.getTableName(i));
        }

        int rowCount = 0;
        while (rs.next()) {
            if (maxRows > 0 && rowCount >= maxRows) {
                grid.setTruncated(true);
                break;
            }
            List<Object> row = new ArrayList<>(colCount);
            for (int i = 1; i <= colCount; i++) {
                row.add(rs.getObject(i));
            }
            grid.getRows().add(row);
            rowCount++;
        }
        return grid;
    }

    private void recordHistory(ActiveConnectionSession session, String sql, QueryExecutionResult result) {
        if (historyRepository == null) {
            return;
        }
        try {
            QueryHistoryEntry entry = new QueryHistoryEntry();
            entry.setConnectionId(session.getProfile().getId() > 0 ? session.getProfile().getId() : null);
            entry.setConnectionName(session.getProfile().getName());
            entry.setDatabaseName(session.getActiveDatabase());
            entry.setSqlText(sql);
            entry.setQueryType(result.getQueryType());
            entry.setExecutedAt(result.getExecutedAt());
            entry.setDurationMs(result.getDurationMs());
            long rows = result.getResultGrids().isEmpty()
                    ? result.getTotalRowsAffected()
                    : result.getResultGrids().get(0).getRows().size();
            entry.setRowsAffected(rows);
            entry.setSuccess(result.isSuccess());
            entry.setErrorMessage(result.getErrorMessage());
            historyRepository.record(entry);
        } catch (Exception e) {
            LOG.warn("Failed to record query history: {}", e.getMessage());
        }
    }
}
