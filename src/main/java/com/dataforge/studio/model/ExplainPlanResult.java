package com.dataforge.studio.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Results of query analysis and database EXPLAIN plan inspection.
 * Strictly separates measured execution metrics from database-provided plan estimates.
 */
public class ExplainPlanResult {
    private String queryType;
    private boolean supported;
    private String explainSql;
    private String rawPlanText;
    private final List<String> referencedTables = new ArrayList<>();
    private final List<String> planLines = new ArrayList<>();
    private String maskedParametersSummary;
    private long explainDurationMs;
    private String warningMessage;

    public String getQueryType() {
        return queryType;
    }

    public void setQueryType(String queryType) {
        this.queryType = queryType;
    }

    public boolean isSupported() {
        return supported;
    }

    public void setSupported(boolean supported) {
        this.supported = supported;
    }

    public String getExplainSql() {
        return explainSql;
    }

    public void setExplainSql(String explainSql) {
        this.explainSql = explainSql;
    }

    public String getRawPlanText() {
        return rawPlanText;
    }

    public void setRawPlanText(String rawPlanText) {
        this.rawPlanText = rawPlanText;
    }

    public List<String> getReferencedTables() {
        return referencedTables;
    }

    public List<String> getPlanLines() {
        return planLines;
    }

    public String getMaskedParametersSummary() {
        return maskedParametersSummary;
    }

    public void setMaskedParametersSummary(String maskedParametersSummary) {
        this.maskedParametersSummary = maskedParametersSummary;
    }

    public long getExplainDurationMs() {
        return explainDurationMs;
    }

    public void setExplainDurationMs(long explainDurationMs) {
        this.explainDurationMs = explainDurationMs;
    }

    public String getWarningMessage() {
        return warningMessage;
    }

    public void setWarningMessage(String warningMessage) {
        this.warningMessage = warningMessage;
    }
}
