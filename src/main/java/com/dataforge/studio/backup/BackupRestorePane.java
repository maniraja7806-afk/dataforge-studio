package com.dataforge.studio.backup;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.service.DataForgeContext;
import com.dataforge.studio.util.AppPaths;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Database Backup & Restore workspace with tool pre-checks and verified execution logs.
 */
public class BackupRestorePane extends VBox {

    private final DataForgeContext context;
    private final ComboBox<ActiveConnectionSession> connectionBox = new ComboBox<>();
    private final RadioButton backupRadio = new RadioButton("Backup Database");
    private final RadioButton restoreRadio = new RadioButton("Restore Database (Destructive)");
    private final TextField fileField = new TextField();
    private final Label toolStatusLabel = new Label();
    private final TextArea logArea = new TextArea();

    public BackupRestorePane(DataForgeContext context) {
        this.context = context;
        setSpacing(10);
        setPadding(new Insets(12));
        buildUi();
        refreshConnections();
    }

    private void buildUi() {
        ToggleGroup group = new ToggleGroup();
        backupRadio.setToggleGroup(group);
        restoreRadio.setToggleGroup(group);
        backupRadio.setSelected(true);
        group.selectedToggleProperty().addListener((o, a, b) -> updateToolStatus());

        connectionBox.setPrefWidth(280);
        connectionBox.setCellFactory(lv -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getProfile().getName() + " (" + item.getEngine() + ")");
            }
        });
        connectionBox.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getProfile().getName() + " (" + item.getEngine() + ")");
            }
        });
        connectionBox.valueProperty().addListener((o, a, b) -> updateToolStatus());

        Button refreshBtn = new Button("Refresh");
        refreshBtn.setOnAction(e -> refreshConnections());

        Button browseBtn = new Button("Browse...");
        browseBtn.setOnAction(e -> browseFile());

        fileField.setPrefWidth(420);
        fileField.setText(AppPaths.getDefaultBackupsDir().resolve("backup.db").toString());

        GridPane gp = new GridPane();
        gp.setHgap(10);
        gp.setVgap(8);
        gp.add(new Label("Connection:"), 0, 0);
        gp.add(new HBox(8, connectionBox, refreshBtn), 1, 0);
        gp.add(new Label("Operation:"), 0, 1);
        gp.add(new HBox(16, backupRadio, restoreRadio), 1, 1);
        gp.add(new Label("Backup File:"), 0, 2);
        gp.add(new HBox(8, fileField, browseBtn), 1, 2);
        gp.add(new Label("Tool Check:"), 0, 3);
        gp.add(toolStatusLabel, 1, 3);

        Button runBtn = new Button("Run Operation");
        runBtn.getStyleClass().add("primary-btn");
        runBtn.setOnAction(e -> runOperation());

        logArea.setEditable(false);
        logArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px;");
        VBox.setVgrow(logArea, Priority.ALWAYS);

        getChildren().addAll(gp, new HBox(runBtn), new Label("Execution Output:"), logArea);
    }

    public void refreshConnections() {
        connectionBox.setItems(FXCollections.observableArrayList(context.getConnectionManager().getActiveSessions()));
        if (!connectionBox.getItems().isEmpty() && connectionBox.getValue() == null) {
            connectionBox.getSelectionModel().selectFirst();
        }
        updateToolStatus();
    }

    private void updateToolStatus() {
        ActiveConnectionSession session = connectionBox.getValue();
        if (session == null) {
            toolStatusLabel.setText("Select an active connection.");
            return;
        }
        DatabaseEngine engine = session.getEngine();
        if (engine == DatabaseEngine.SQLITE) {
            toolStatusLabel.setText("SQLite built-in online backup (VACUUM INTO) ready.");
            toolStatusLabel.setStyle("-fx-text-fill: #4ade80;");
        } else if (engine == DatabaseEngine.SQLSERVER) {
            toolStatusLabel.setText("Uses SQL Server BACKUP/RESTORE T-SQL commands (server filesystem path).");
            toolStatusLabel.setStyle("-fx-text-fill: #fbbf24;");
        } else {
            boolean isRestore = restoreRadio.isSelected();
            Optional<Path> tool = context.getBackupRestoreService().resolveToolPath(engine, isRestore, context.getSettings());
            if (tool.isPresent()) {
                toolStatusLabel.setText("Found tool: " + tool.get());
                toolStatusLabel.setStyle("-fx-text-fill: #4ade80;");
            } else {
                toolStatusLabel.setText("Required CLI tool not found on PATH or Settings.");
                toolStatusLabel.setStyle("-fx-text-fill: #f87171;");
            }
        }
    }

    private void browseFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(backupRadio.isSelected() ? "Choose Backup Destination" : "Select Backup File to Restore");
        String defaultDir = context.getSettings().getDefaultBackupLocation();
        if (defaultDir != null && !defaultDir.isBlank()) {
            File d = new File(defaultDir);
            if (d.isDirectory()) chooser.setInitialDirectory(d);
        }
        File chosen = backupRadio.isSelected()
                ? chooser.showSaveDialog(getScene().getWindow())
                : chooser.showOpenDialog(getScene().getWindow());
        if (chosen != null) {
            fileField.setText(chosen.getAbsolutePath());
        }
    }

    private void runOperation() {
        ActiveConnectionSession session = connectionBox.getValue();
        if (session == null) {
            new Alert(Alert.AlertType.WARNING, "Please select an active connection.", ButtonType.OK).showAndWait();
            return;
        }
        Path file = Path.of(fileField.getText().trim());
        boolean isRestore = restoreRadio.isSelected();

        if (isRestore) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "RESTORE is destructive and will overwrite data in '" + session.getProfile().getName()
                            + "' from:\n" + file + "\n\nContinue?",
                    ButtonType.YES, ButtonType.NO);
            confirm.setTitle("Confirm Destructive Restore");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                return;
            }
        }

        logArea.clear();
        context.getBackgroundExecutor().submit(() -> {
            var res = isRestore
                    ? context.getBackupRestoreService().restore(
                    session, file, context.getSettings(),
                    line -> Platform.runLater(() -> logArea.appendText(line + "\n")))
                    : context.getBackupRestoreService().backup(
                    session, file, context.getSettings(),
                    line -> Platform.runLater(() -> logArea.appendText(line + "\n")));

            Platform.runLater(() -> {
                logArea.appendText("\nResult: " + res.message() + "\n");
                for (String w : res.warnings()) {
                    logArea.appendText("Warning: " + w + "\n");
                }
                Alert.AlertType type = res.success() ? Alert.AlertType.INFORMATION : Alert.AlertType.ERROR;
                new Alert(type, res.message(), ButtonType.OK).showAndWait();
            });
        });
    }
}
