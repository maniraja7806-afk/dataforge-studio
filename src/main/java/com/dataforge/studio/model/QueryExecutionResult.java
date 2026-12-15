package com.dataforge.studio.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Captures the outcome of executing a SQL statement or multi-statement script.
 */
public class QueryExecutionResult {

    public static class ResultGrid {
        private final List<String> columnNames = new ArrayList<>();
        private final List<String> columnTypes = new ArrayList<>();
        private final List<String> columnTableNames = new ArrayList<>();
        private final List<List<Object>> rows = new ArrayList<>();
        private boolean truncated;

        public List<String> getColumnNames() {
            return columnNames;
        }

        public List<String> getColumnTypes() {
            return columnTypes;
        }

        public List<String> getColumnTableNames() {
            return columnTableNames;
        }

        public List<List<Object>> getRows() {
            return rows;
        }

        public boolean isTruncated() {
            return truncated;
        }

        public void setTruncated(boolean truncated) {
            this.truncated = truncated;
        }
    }

    private String sqlText;
    private String queryType;
    private boolean success;
    private String errorMessage;
    private String sqlState;
    private int errorCode;
    private long durationMs;
    private long totalRowsAffected;
    private Instant executedAt = Instant.now();
    private final List<ResultGrid> resultGrids = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private String sourceTableName;
    private String sourceSchemaName;

    public String getSqlText() {
        return sqlText;
    }

    public void setSqlText(String sqlText) {
        this.sqlText = sqlText;
    }

    public String getQueryType() {
        return queryType;
    }

    public void setQueryType(String queryType) {
        this.queryType = queryType;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getSqlState() {
        return sqlState;
    }

    public void setSqlState(String sqlState) {
        this.sqlState = sqlState;
    }

    public int getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(int errorCode) {
        this.errorCode = errorCode;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public long getTotalRowsAffected() {
        return totalRowsAffected;
    }

    public void setTotalRowsAffected(long totalRowsAffected) {
        this.totalRowsAffected = totalRowsAffected;
    }

    public Instant getExecutedAt() {
        return executedAt;
    }

    public void setExecutedAt(Instant executedAt) {
        this.executedAt = executedAt;
    }

    public List<ResultGrid> getResultGrids() {
        return resultGrids;
    }

    public List<String> getMessages() {
        return messages;
    }

    public String getSourceTableName() {
        return sourceTableName;
    }

    public void setSourceTableName(String sourceTableName) {
        this.sourceTableName = sourceTableName;
    }

    public String getSourceSchemaName() {
        return sourceSchemaName;
    }

    public void setSourceSchemaName(String sourceSchemaName) {
        this.sourceSchemaName = sourceSchemaName;
    }
}
