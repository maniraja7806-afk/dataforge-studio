package com.dataforge.studio.model;

/**
 * Application-wide user preferences persisted in SQLite.
 */
public class AppSettings {

    public enum SqlFormattingStyle {
        STANDARD_UPPER("Keywords Uppercase"),
        STANDARD_LOWER("Keywords Lowercase"),
        COMPACT("Compact");

        private final String label;

        SqlFormattingStyle(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private String theme = "Graphite Dark";
    private String editorFontFamily = "Consolas";
    private int editorFontSize = 13;
    private SqlFormattingStyle formattingStyle = SqlFormattingStyle.STANDARD_UPPER;
    private int tabSize = 4;
    private boolean autoCompleteEnabled = true;
    private boolean autoCompleteAutoPopup = true;
    private int queryTimeoutSeconds = 60;
    private int resultRowLimit = 1000;
    private int connectionTimeoutSeconds = 15;
    private String defaultExportLocation = "";
    private int historyRetentionDays = 90;
    private boolean encryptCredentials = true;
    private String logLevel = "INFO";
    private String defaultBackupLocation = "";
    private String pgDumpPath = "";
    private String mysqldumpPath = "";

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    public String getEditorFontFamily() {
        return editorFontFamily;
    }

    public void setEditorFontFamily(String editorFontFamily) {
        this.editorFontFamily = editorFontFamily;
    }

    public int getEditorFontSize() {
        return editorFontSize;
    }

    public void setEditorFontSize(int editorFontSize) {
        this.editorFontSize = editorFontSize;
    }

    public SqlFormattingStyle getFormattingStyle() {
        return formattingStyle;
    }

    public void setFormattingStyle(SqlFormattingStyle formattingStyle) {
        this.formattingStyle = formattingStyle;
    }

    public int getTabSize() {
        return tabSize;
    }

    public void setTabSize(int tabSize) {
        this.tabSize = tabSize;
    }

    public boolean isAutoCompleteEnabled() {
        return autoCompleteEnabled;
    }

    public void setAutoCompleteEnabled(boolean autoCompleteEnabled) {
        this.autoCompleteEnabled = autoCompleteEnabled;
    }

    public boolean isAutoCompleteAutoPopup() {
        return autoCompleteAutoPopup;
    }

    public void setAutoCompleteAutoPopup(boolean autoCompleteAutoPopup) {
        this.autoCompleteAutoPopup = autoCompleteAutoPopup;
    }

    public int getQueryTimeoutSeconds() {
        return queryTimeoutSeconds;
    }

    public void setQueryTimeoutSeconds(int queryTimeoutSeconds) {
        this.queryTimeoutSeconds = queryTimeoutSeconds;
    }

    public int getResultRowLimit() {
        return resultRowLimit;
    }

    public void setResultRowLimit(int resultRowLimit) {
        this.resultRowLimit = resultRowLimit;
    }

    public int getConnectionTimeoutSeconds() {
        return connectionTimeoutSeconds;
    }

    public void setConnectionTimeoutSeconds(int connectionTimeoutSeconds) {
        this.connectionTimeoutSeconds = connectionTimeoutSeconds;
    }

    public String getDefaultExportLocation() {
        return defaultExportLocation;
    }

    public void setDefaultExportLocation(String defaultExportLocation) {
        this.defaultExportLocation = defaultExportLocation;
    }

    public int getHistoryRetentionDays() {
        return historyRetentionDays;
    }

    public void setHistoryRetentionDays(int historyRetentionDays) {
        this.historyRetentionDays = historyRetentionDays;
    }

    public boolean isEncryptCredentials() {
        return encryptCredentials;
    }

    public void setEncryptCredentials(boolean encryptCredentials) {
        this.encryptCredentials = encryptCredentials;
    }

    public String getLogLevel() {
        return logLevel;
    }

    public void setLogLevel(String logLevel) {
        this.logLevel = logLevel;
    }

    public String getDefaultBackupLocation() {
        return defaultBackupLocation;
    }

    public void setDefaultBackupLocation(String defaultBackupLocation) {
        this.defaultBackupLocation = defaultBackupLocation;
    }

    public String getPgDumpPath() {
        return pgDumpPath;
    }

    public void setPgDumpPath(String pgDumpPath) {
        this.pgDumpPath = pgDumpPath;
    }

    public String getMysqldumpPath() {
        return mysqldumpPath;
    }

    public void setMysqldumpPath(String mysqldumpPath) {
        this.mysqldumpPath = mysqldumpPath;
    }
}
