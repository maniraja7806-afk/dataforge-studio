package com.dataforge.studio.repository;

import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.util.AppPaths;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Persists application settings in the SQLite {@code application_settings} table.
 */
public class SettingsRepository {

    private final MetadataDatabase database;

    public SettingsRepository(MetadataDatabase database) {
        this.database = database;
    }

    public AppSettings load() {
        Map<String, String> map = new HashMap<>();
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT setting_key, setting_value FROM application_settings");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getString("setting_key"), rs.getString("setting_value"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load application settings", e);
        }

        AppSettings s = new AppSettings();
        s.setTheme(map.getOrDefault("theme", s.getTheme()));
        s.setEditorFontFamily(map.getOrDefault("editorFontFamily", s.getEditorFontFamily()));
        s.setEditorFontSize(parseInt(map.get("editorFontSize"), s.getEditorFontSize()));
        try {
            if (map.containsKey("formattingStyle")) {
                s.setFormattingStyle(AppSettings.SqlFormattingStyle.valueOf(map.get("formattingStyle")));
            }
        } catch (IllegalArgumentException ignored) {
        }
        s.setTabSize(parseInt(map.get("tabSize"), s.getTabSize()));
        s.setAutoCompleteEnabled(parseBool(map.get("autoCompleteEnabled"), s.isAutoCompleteEnabled()));
        s.setAutoCompleteAutoPopup(parseBool(map.get("autoCompleteAutoPopup"), s.isAutoCompleteAutoPopup()));
        s.setQueryTimeoutSeconds(parseInt(map.get("queryTimeoutSeconds"), s.getQueryTimeoutSeconds()));
        s.setResultRowLimit(parseInt(map.get("resultRowLimit"), s.getResultRowLimit()));
        s.setConnectionTimeoutSeconds(parseInt(map.get("connectionTimeoutSeconds"), s.getConnectionTimeoutSeconds()));
        s.setDefaultExportLocation(map.getOrDefault("defaultExportLocation",
                AppPaths.getDefaultExportsDir().toString()));
        s.setHistoryRetentionDays(parseInt(map.get("historyRetentionDays"), s.getHistoryRetentionDays()));
        s.setEncryptCredentials(parseBool(map.get("encryptCredentials"), s.isEncryptCredentials()));
        s.setLogLevel(map.getOrDefault("logLevel", s.getLogLevel()));
        s.setDefaultBackupLocation(map.getOrDefault("defaultBackupLocation",
                AppPaths.getDefaultBackupsDir().toString()));
        s.setPgDumpPath(map.getOrDefault("pgDumpPath", ""));
        s.setMysqldumpPath(map.getOrDefault("mysqldumpPath", ""));
        return s;
    }

    public void save(AppSettings settings) {
        Map<String, String> entries = Map.ofEntries(
                Map.entry("theme", settings.getTheme()),
                Map.entry("editorFontFamily", settings.getEditorFontFamily()),
                Map.entry("editorFontSize", String.valueOf(settings.getEditorFontSize())),
                Map.entry("formattingStyle", settings.getFormattingStyle().name()),
                Map.entry("tabSize", String.valueOf(settings.getTabSize())),
                Map.entry("autoCompleteEnabled", String.valueOf(settings.isAutoCompleteEnabled())),
                Map.entry("autoCompleteAutoPopup", String.valueOf(settings.isAutoCompleteAutoPopup())),
                Map.entry("queryTimeoutSeconds", String.valueOf(settings.getQueryTimeoutSeconds())),
                Map.entry("resultRowLimit", String.valueOf(settings.getResultRowLimit())),
                Map.entry("connectionTimeoutSeconds", String.valueOf(settings.getConnectionTimeoutSeconds())),
                Map.entry("defaultExportLocation", nullToEmpty(settings.getDefaultExportLocation())),
                Map.entry("historyRetentionDays", String.valueOf(settings.getHistoryRetentionDays())),
                Map.entry("encryptCredentials", String.valueOf(settings.isEncryptCredentials())),
                Map.entry("logLevel", settings.getLogLevel()),
                Map.entry("defaultBackupLocation", nullToEmpty(settings.getDefaultBackupLocation())),
                Map.entry("pgDumpPath", nullToEmpty(settings.getPgDumpPath())),
                Map.entry("mysqldumpPath", nullToEmpty(settings.getMysqldumpPath()))
        );

        String sql = """
                INSERT INTO application_settings(setting_key, setting_value, updated_at)
                VALUES (?, ?, ?)
                ON CONFLICT(setting_key) DO UPDATE SET
                    setting_value = excluded.setting_value,
                    updated_at = excluded.updated_at
                """;
        String now = Instant.now().toString();
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setAutoCommit(false);
            for (Map.Entry<String, String> e : entries.entrySet()) {
                ps.setString(1, e.getKey());
                ps.setString(2, e.getValue());
                ps.setString(3, now);
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to persist application settings", e);
        }
    }

    private int parseInt(String val, int fallback) {
        if (val == null || val.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private boolean parseBool(String val, boolean fallback) {
        if (val == null || val.isBlank()) {
            return fallback;
        }
        return Boolean.parseBoolean(val.trim());
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
