package com.dataforge.studio.controller;

import com.dataforge.studio.database.connection.ConnectionManager;
import com.dataforge.studio.database.dialect.DialectRegistry;
import com.dataforge.studio.model.ConnectionGroup;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.util.List;

/**
 * Dialog for creating, editing, duplicating, and testing JDBC database connections.
 */
public class ConnectionDialog extends Dialog<ConnectionProfile> {

    private final DataForgeContext context;
    private final ConnectionProfile editingProfile;

    private final TextField nameField = new TextField();
    private final ComboBox<DatabaseEngine> engineBox = new ComboBox<>();
    private final ComboBox<ConnectionGroup> groupBox = new ComboBox<>();
    private final TextField hostField = new TextField("localhost");
    private final TextField portField = new TextField();
    private final TextField databaseField = new TextField();
    private final Button browseSqliteBtn = new Button("Browse...");
    private final TextField usernameField = new TextField();
    private final PasswordField passwordField = new PasswordField();
    private final CheckBox customUrlCheck = new CheckBox("Use custom JDBC URL");
    private final TextField customUrlField = new TextField();
    private final CheckBox sslCheck = new CheckBox("Enable SSL / TLS");
    private final ComboBox<String> sslModeBox = new ComboBox<>();
    private final Spinner<Integer> timeoutSpinner = new Spinner<>(2, 120, 15);
    private final CheckBox favoriteCheck = new CheckBox("Favorite connection");
    private final Label testResultLabel = new Label();

    private boolean passwordModified = false;

    public ConnectionDialog(DataForgeContext context, ConnectionProfile existing) {
        this.context = context;
        this.editingProfile = existing;

        setTitle(existing == null ? "New Database Connection" : "Edit Connection: " + existing.getName());
        setResizable(true);
        getDialogPane().setPrefWidth(560);

        ButtonType saveBtnType = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(saveBtnType, ButtonType.CANCEL);

        buildForm();
        populateFromExisting();

        Button saveBtn = (Button) getDialogPane().lookupButton(saveBtnType);
        saveBtn.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
            ConnectionProfile candidate = buildCandidateProfile();
            List<String> errors = context.getConnectionManager().validateProfile(candidate);
            if (!errors.isEmpty()) {
                testResultLabel.setText(String.join(" ", errors));
                testResultLabel.setStyle("-fx-text-fill: #f87171;");
                ev.consume();
            }
        });

        setResultConverter(btn -> {
            if (btn != saveBtnType) return null;
            ConnectionProfile candidate = buildCandidateProfile();
            boolean updatePwd = existing == null || passwordModified || !passwordField.getText().isEmpty();
            return context.getConnectionManager().saveProfile(candidate, passwordField.getText(), updatePwd);
        });
    }

    private void buildForm() {
        GridPane gp = new GridPane();
        gp.setHgap(10);
        gp.setVgap(8);
        gp.setPadding(new Insets(14));

        engineBox.getItems().addAll(DatabaseEngine.values());
        engineBox.setValue(DatabaseEngine.SQLITE);
        engineBox.valueProperty().addListener((o, oldEng, newEng) -> {
            if (newEng != null) {
                portField.setText(newEng.getDefaultPort() > 0 ? String.valueOf(newEng.getDefaultPort()) : "");
                updateEngineFieldStates(newEng);
            }
        });

        groupBox.getItems().addAll(context.getConnectionRepository().findAllGroups());
        if (!groupBox.getItems().isEmpty()) {
            groupBox.getSelectionModel().selectFirst();
        }

        browseSqliteBtn.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Select or Create SQLite Database File");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQLite Database", "*.db", "*.sqlite", "*.sqlite3", "*.*"));
            File f = fc.showSaveDialog(getDialogPane().getScene().getWindow());
            if (f != null) {
                databaseField.setText(f.getAbsolutePath());
                if (nameField.getText().isBlank()) {
                    nameField.setText(f.getName());
                }
            }
        });

        passwordField.textProperty().addListener((o, a, b) -> passwordModified = true);
        customUrlField.setDisable(true);
        customUrlCheck.selectedProperty().addListener((o, a, b) -> customUrlField.setDisable(!b));

        sslModeBox.getItems().addAll("prefer", "require", "verify-ca", "verify-full", "trust");
        sslModeBox.setValue("prefer");

        Button testBtn = new Button("Test Connection");
        testBtn.getStyleClass().add("primary-btn");
        testBtn.setOnAction(e -> runConnectionTest());

        int r = 0;
        gp.add(new Label("Connection Name:"), 0, r);
        gp.add(nameField, 1, r++);
        gp.add(new Label("Database Engine:"), 0, r);
        gp.add(engineBox, 1, r++);
        gp.add(new Label("Group:"), 0, r);
        gp.add(groupBox, 1, r++);
        gp.add(new Label("Host:"), 0, r);
        gp.add(hostField, 1, r++);
        gp.add(new Label("Port:"), 0, r);
        gp.add(portField, 1, r++);
        gp.add(new Label("Database / File Path:"), 0, r);
        gp.add(new HBox(6, databaseField, browseSqliteBtn), 1, r++);
        gp.add(new Label("Username:"), 0, r);
        gp.add(usernameField, 1, r++);
        gp.add(new Label("Password:"), 0, r);
        gp.add(passwordField, 1, r++);
        gp.add(customUrlCheck, 0, r);
        gp.add(customUrlField, 1, r++);
        gp.add(sslCheck, 0, r);
        gp.add(sslModeBox, 1, r++);
        gp.add(new Label("Timeout (sec):"), 0, r);
        gp.add(timeoutSpinner, 1, r++);
        gp.add(favoriteCheck, 1, r++);
        gp.add(testBtn, 0, r);
        gp.add(testResultLabel, 1, r);

        databaseField.setPrefWidth(270);
        testResultLabel.setWrapText(true);
        getDialogPane().setContent(gp);
        updateEngineFieldStates(engineBox.getValue());
    }

    private void updateEngineFieldStates(DatabaseEngine engine) {
        boolean isNet = engine != null && engine.isNetworkEngine();
        hostField.setDisable(!isNet);
        portField.setDisable(!isNet);
        usernameField.setDisable(!isNet);
        passwordField.setDisable(!isNet);
        sslCheck.setDisable(!isNet);
        sslModeBox.setDisable(!isNet);
        browseSqliteBtn.setVisible(!isNet);
        browseSqliteBtn.setManaged(!isNet);
        if (!isNet) {
            databaseField.setPromptText("C:\\path\\to\\database.db or :memory:");
        } else {
            databaseField.setPromptText("Database name");
        }
    }

    private void populateFromExisting() {
        if (editingProfile == null) {
            timeoutSpinner.getValueFactory().setValue(context.getSettings().getConnectionTimeoutSeconds());
            return;
        }
        nameField.setText(editingProfile.getName());
        engineBox.setValue(editingProfile.getEngine());
        hostField.setText(editingProfile.getHost());
        portField.setText(editingProfile.getPort() > 0 ? String.valueOf(editingProfile.getPort()) : "");
        databaseField.setText(editingProfile.getDatabaseName());
        usernameField.setText(editingProfile.getUsername());
        if (editingProfile.getEncryptedPassword() != null && !editingProfile.getEncryptedPassword().isBlank()) {
            passwordField.setPromptText("Saved securely via Windows DPAPI (leave blank to keep)");
        }
        customUrlCheck.setSelected(editingProfile.isUseCustomJdbcUrl());
        customUrlField.setText(editingProfile.getCustomJdbcUrl());
        sslCheck.setSelected(editingProfile.isSslEnabled());
        sslModeBox.setValue(editingProfile.getSslMode() == null ? "prefer" : editingProfile.getSslMode());
        timeoutSpinner.getValueFactory().setValue(Math.max(2, editingProfile.getConnectionTimeoutSeconds()));
        favoriteCheck.setSelected(editingProfile.isFavorite());
        if (editingProfile.getGroupId() != null) {
            for (ConnectionGroup g : groupBox.getItems()) {
                if (g.getId() == editingProfile.getGroupId()) {
                    groupBox.setValue(g);
                    break;
                }
            }
        }
        passwordModified = false;
    }

    private ConnectionProfile buildCandidateProfile() {
        ConnectionProfile p = editingProfile != null ? editingProfile : new ConnectionProfile();
        p.setName(nameField.getText().trim());
        p.setEngine(engineBox.getValue());
        p.setHost(hostField.getText().trim());
        int port = 0;
        try {
            if (!portField.getText().isBlank()) {
                port = Integer.parseInt(portField.getText().trim());
            }
        } catch (NumberFormatException ignored) {
        }
        p.setPort(port > 0 ? port : p.getEngine().getDefaultPort());
        p.setDatabaseName(databaseField.getText().trim());
        p.setUsername(usernameField.getText().trim());
        p.setUseCustomJdbcUrl(customUrlCheck.isSelected());
        p.setCustomJdbcUrl(customUrlField.getText().trim());
        p.setSslEnabled(sslCheck.isSelected());
        p.setSslMode(sslModeBox.getValue());
        p.setConnectionTimeoutSeconds(timeoutSpinner.getValue());
        p.setFavorite(favoriteCheck.isSelected());
        ConnectionGroup grp = groupBox.getValue();
        if (grp != null) {
            p.setGroupId(grp.getId());
            p.setGroupName(grp.getName());
        }
        if (customUrlField.getText().isBlank() && !customUrlCheck.isSelected()) {
            customUrlField.setText(DialectRegistry.forEngine(p.getEngine()).buildJdbcUrl(p));
        }
        return p;
    }

    private void runConnectionTest() {
        ConnectionProfile candidate = buildCandidateProfile();
        String overridePwd = passwordModified || !passwordField.getText().isEmpty()
                ? passwordField.getText() : null;

        testResultLabel.setText("Testing connection...");
        testResultLabel.setStyle("-fx-text-fill: #93c5fd;");

        context.getBackgroundExecutor().submit(() -> {
            ConnectionManager.ConnectionTestResult res =
                    context.getConnectionManager().testConnection(candidate, overridePwd);
            Platform.runLater(() -> {
                if (res.success()) {
                    testResultLabel.setText("Connected (" + res.latencyMs() + " ms): " + res.serverVersion());
                    testResultLabel.setStyle("-fx-text-fill: #4ade80;");
                } else {
                    testResultLabel.setText("Failed: " + res.message());
                    testResultLabel.setStyle("-fx-text-fill: #f87171;");
                }
            });
        });
    }
}
