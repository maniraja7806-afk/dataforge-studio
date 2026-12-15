package com.dataforge.studio.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Structural comparison report between a source schema and a target schema.
 */
public class SchemaDiffResult {

    public enum DiffStatus {
        IDENTICAL,
        ONLY_IN_SOURCE,
        ONLY_IN_TARGET,
        MODIFIED
    }

    public static class ItemDiff {
        private String objectType;
        private String objectName;
        private String parentTable;
        private DiffStatus status;
        private String sourceDetail;
        private String targetDetail;
        private String migrationSql;

        public ItemDiff() {
        }

        public ItemDiff(String objectType, String objectName, String parentTable, DiffStatus status,
                        String sourceDetail, String targetDetail, String migrationSql) {
            this.objectType = objectType;
            this.objectName = objectName;
            this.parentTable = parentTable;
            this.status = status;
            this.sourceDetail = sourceDetail;
            this.targetDetail = targetDetail;
            this.migrationSql = migrationSql;
        }

        public String getObjectType() {
            return objectType;
        }

        public String getObjectName() {
            return objectName;
        }

        public String getParentTable() {
            return parentTable;
        }

        public DiffStatus getStatus() {
            return status;
        }

        public String getSourceDetail() {
            return sourceDetail;
        }

        public String getTargetDetail() {
            return targetDetail;
        }

        public String getMigrationSql() {
            return migrationSql;
        }
    }

    private String sourceLabel;
    private String targetLabel;
    private final List<ItemDiff> differences = new ArrayList<>();
    private String fullMigrationScript = "";

    public String getSourceLabel() {
        return sourceLabel;
    }

    public void setSourceLabel(String sourceLabel) {
        this.sourceLabel = sourceLabel;
    }

    public String getTargetLabel() {
        return targetLabel;
    }

    public void setTargetLabel(String targetLabel) {
        this.targetLabel = targetLabel;
    }

    public List<ItemDiff> getDifferences() {
        return differences;
    }

    public String getFullMigrationScript() {
        return fullMigrationScript;
    }

    public void setFullMigrationScript(String fullMigrationScript) {
        this.fullMigrationScript = fullMigrationScript;
    }
}
