package com.dataforge.studio.controller;

import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.service.DataForgeContext;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.File;

/**
 * Application preferences dialog persisted to SQLite {@code application_settings}.
 */
public class SettingsDialog extends Dialog<AppSettings> {

    public SettingsDialog(DataForgeContext context) {
        setTitle("DataForge Studio Settings");
        setResizable(true);
        getDialogPane().setPrefWidth(620);

        ButtonType saveType = new ButtonType("Save Settings", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(saveType, ButtonType.CANCEL);

        AppSettings current = context.getSettings();

        ComboBox<String> themeBox = new ComboBox<>();
        themeBox.getItems().addAll("Graphite Dark");
        themeBox.setValue(current.getTheme());

        ComboBox<String> fontBox = new ComboBox<>();
        fontBox.getItems().addAll("Consolas", "JetBrains Mono", "Cascadia Code", "Courier New");
        fontBox.setEditable(true);
        fontBox.setValue(current.getEditorFontFamily());

        Spinner<Integer> fontSizeSpinner = new Spinner<>(10, 24, current.getEditorFontSize());
        ComboBox<AppSettings.SqlFormattingStyle> formatStyleBox = new ComboBox<>();
        formatStyleBox.getItems().addAll(AppSettings.SqlFormattingStyle.values());
        formatStyleBox.setValue(current.getFormattingStyle());

        Spinner<Integer> tabSizeSpinner = new Spinner<>(2, 8, current.getTabSize());
        CheckBox autoCompCheck = new CheckBox("Enable SQL Autocomplete");
        autoCompCheck.setSelected(current.isAutoCompleteEnabled());
        CheckBox autoPopupCheck = new CheckBox("Auto-open suggestions while typing");
        autoPopupCheck.setSelected(current.isAutoCompleteAutoPopup());

        Spinner<Integer> queryTimeoutSpinner = new Spinner<>(5, 600, current.getQueryTimeoutSeconds(), 5);
        Spinner<Integer> rowLimitSpinner = new Spinner<>(100, 100000, current.getResultRowLimit(), 100);
        Spinner<Integer> connTimeoutSpinner = new Spinner<>(2, 120, current.getConnectionTimeoutSeconds());
        Spinner<Integer> historyRetentionSpinner = new Spinner<>(7, 3650, current.getHistoryRetentionDays(), 15);

        TextField exportDirField = new TextField(current.getDefaultExportLocation());
        exportDirField.setPrefWidth(260);
        Button browseExportBtn = new Button("Browse...");
        browseExportBtn.setOnAction(e -> chooseDir(exportDirField));

        TextField backupDirField = new TextField(current.getDefaultBackupLocation());
        backupDirField.setPrefWidth(260);
        Button browseBackupBtn = new Button("Browse...");
        browseBackupBtn.setOnAction(e -> chooseDir(backupDirField));

        TextField pgDumpField = new TextField(current.getPgDumpPath());
        pgDumpField.setPrefWidth(260);
        Button browsePgBtn = new Button("Browse...");
        browsePgBtn.setOnAction(e -> chooseFile(pgDumpField));

        TextField mysqldumpField = new TextField(current.getMysqldumpPath());
        mysqldumpField.setPrefWidth(260);
        Button browseMyBtn = new Button("Browse...");
        browseMyBtn.setOnAction(e -> chooseFile(mysqldumpField));

        ComboBox<String> logLevelBox = new ComboBox<>();
        logLevelBox.getItems().addAll("INFO", "DEBUG", "WARN", "ERROR");
        logLevelBox.setValue(current.getLogLevel());

        Label vaultLbl = new Label(context.getCredentialVault().getMechanismName());
        vaultLbl.setStyle("-fx-text-fill: #4ade80;");

        GridPane gp = new GridPane();
        gp.setHgap(12);
        gp.setVgap(8);
        gp.setPadding(new Insets(14));

        int r = 0;
        gp.add(new Label("Theme:"), 0, r); gp.add(themeBox, 1, r++);
        gp.add(new Label("Editor Font:"), 0, r); gp.add(fontBox, 1, r++);
        gp.add(new Label("Editor Font Size:"), 0, r); gp.add(fontSizeSpinner, 1, r++);
        gp.add(new Label("SQL Formatting Style:"), 0, r); gp.add(formatStyleBox, 1, r++);
        gp.add(new Label("Tab Size:"), 0, r); gp.add(tabSizeSpinner, 1, r++);
        gp.add(autoCompCheck, 1, r++);
        gp.add(autoPopupCheck, 1, r++);
        gp.add(new Label("Query Timeout (sec):"), 0, r); gp.add(queryTimeoutSpinner, 1, r++);
        gp.add(new Label("Default Row Limit:"), 0, r); gp.add(rowLimitSpinner, 1, r++);
        gp.add(new Label("Connection Timeout (sec):"), 0, r); gp.add(connTimeoutSpinner, 1, r++);
        gp.add(new Label("History Retention (days):"), 0, r); gp.add(historyRetentionSpinner, 1, r++);
        gp.add(new Label("Default Export Folder:"), 0, r); gp.add(new HBox(6, exportDirField, browseExportBtn), 1, r++);
        gp.add(new Label("Default Backup Folder:"), 0, r); gp.add(new HBox(6, backupDirField, browseBackupBtn), 1, r++);
        gp.add(new Label("pg_dump Executable:"), 0, r); gp.add(new HBox(6, pgDumpField, browsePgBtn), 1, r++);
        gp.add(new Label("mysqldump Executable:"), 0, r); gp.add(new HBox(6, mysqldumpField, browseMyBtn), 1, r++);
        gp.add(new Label("Log Level:"), 0, r); gp.add(logLevelBox, 1, r++);
        gp.add(new Label("Credential Protection:"), 0, r); gp.add(vaultLbl, 1, r);

        getDialogPane().setContent(gp);

        setResultConverter(btn -> {
            if (btn != saveType) return null;
            AppSettings updated = new AppSettings();
            updated.setTheme(themeBox.getValue());
            updated.setEditorFontFamily(fontBox.getValue());
            updated.setEditorFontSize(fontSizeSpinner.getValue());
            updated.setFormattingStyle(formatStyleBox.getValue());
            updated.setTabSize(tabSizeSpinner.getValue());
            updated.setAutoCompleteEnabled(autoCompCheck.isSelected());
            updated.setAutoCompleteAutoPopup(autoPopupCheck.isSelected());
            updated.setQueryTimeoutSeconds(queryTimeoutSpinner.getValue());
            updated.setResultRowLimit(rowLimitSpinner.getValue());
            updated.setConnectionTimeoutSeconds(connTimeoutSpinner.getValue());
            updated.setHistoryRetentionDays(historyRetentionSpinner.getValue());
            updated.setDefaultExportLocation(exportDirField.getText().trim());
            updated.setDefaultBackupLocation(backupDirField.getText().trim());
            updated.setPgDumpPath(pgDumpField.getText().trim());
            updated.setMysqldumpPath(mysqldumpField.getText().trim());
            updated.setLogLevel(logLevelBox.getValue());
            updated.setEncryptCredentials(true);
            context.updateSettings(updated);
            return updated;
        });
    }

    private void chooseDir(TextField target) {
        DirectoryChooser dc = new DirectoryChooser();
        File chosen = dc.showDialog(getDialogPane().getScene().getWindow());
        if (chosen != null) target.setText(chosen.getAbsolutePath());
    }

    private void chooseFile(TextField target) {
        FileChooser fc = new FileChooser();
        File chosen = fc.showOpenDialog(getDialogPane().getScene().getWindow());
        if (chosen != null) target.setText(chosen.getAbsolutePath());
    }
}
