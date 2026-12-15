package com.dataforge.studio.migration;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.model.SchemaDiffResult;
import com.dataforge.studio.model.SchemaDiffResult.DiffStatus;
import com.dataforge.studio.model.SchemaDiffResult.ItemDiff;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.Collection;

/**
 * Interactive Schema Comparison & Migration SQL generator workspace.
 * Never automatically applies generated migration SQL without explicit user review and confirmation.
 */
public class SchemaComparisonPane extends VBox {

    private final DataForgeContext context;
    private final ComboBox<ActiveConnectionSession> sourceConnBox = new ComboBox<>();
    private final TextField sourceSchemaField = new TextField();
    private final ComboBox<ActiveConnectionSession> targetConnBox = new ComboBox<>();
    private final TextField targetSchemaField = new TextField();
    private final TableView<ItemDiff> diffTable = new TableView<>();
    private final TextArea migrationSqlArea = new TextArea();
    private final Label summaryLabel = new Label("Select two active connections and click Compare.");

    public SchemaComparisonPane(DataForgeContext context) {
        this.context = context;
        setSpacing(8);
        setPadding(new Insets(10));
        buildTopControls();
        buildDiffWorkspace();
        refreshActiveConnections();
    }

    private void buildTopControls() {
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);

        setupComboRenderer(sourceConnBox);
        setupComboRenderer(targetConnBox);
        sourceSchemaField.setPromptText("Source schema (optional)");
        sourceSchemaField.setPrefWidth(130);
        targetSchemaField.setPromptText("Target schema (optional)");
        targetSchemaField.setPrefWidth(130);

        sourceConnBox.valueProperty().addListener((o, a, b) -> {
            if (b != null) sourceSchemaField.setText(b.getActiveSchema() == null ? "" : b.getActiveSchema());
        });
        targetConnBox.valueProperty().addListener((o, a, b) -> {
            if (b != null) targetSchemaField.setText(b.getActiveSchema() == null ? "" : b.getActiveSchema());
        });

        Button refreshConnsBtn = new Button("Refresh");
        refreshConnsBtn.setOnAction(e -> refreshActiveConnections());

        Button compareBtn = new Button("Compare Schemas");
        compareBtn.getStyleClass().add("primary-btn");
        compareBtn.setOnAction(e -> runCompare());

        row.getChildren().addAll(
                new Label("Source:"), sourceConnBox, sourceSchemaField,
                new Label("Target:"), targetConnBox, targetSchemaField,
                refreshConnsBtn, compareBtn
        );
        getChildren().addAll(row, summaryLabel);
    }

    private void setupComboRenderer(ComboBox<ActiveConnectionSession> box) {
        box.setPrefWidth(190);
        box.setCellFactory(lv -> new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getProfile().getName());
            }
        });
        box.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getProfile().getName());
            }
        });
    }

    private void buildDiffWorkspace() {
        TableColumn<ItemDiff, String> typeCol = new TableColumn<>("Type");
        typeCol.setPrefWidth(100);
        typeCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getObjectType()));

        TableColumn<ItemDiff, String> tableCol = new TableColumn<>("Parent Table");
        tableCol.setPrefWidth(130);
        tableCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getParentTable()));

        TableColumn<ItemDiff, String> nameCol = new TableColumn<>("Object Name");
        nameCol.setPrefWidth(160);
        nameCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getObjectName()));

        TableColumn<ItemDiff, String> statusCol = new TableColumn<>("Difference");
        statusCol.setPrefWidth(130);
        statusCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getStatus().name()));
        statusCol.setCellFactory(tc -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("diff-source-only", "diff-target-only", "diff-modified");
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    if (item.equals(DiffStatus.ONLY_IN_SOURCE.name())) getStyleClass().add("diff-source-only");
                    else if (item.equals(DiffStatus.ONLY_IN_TARGET.name())) getStyleClass().add("diff-target-only");
                    else if (item.equals(DiffStatus.MODIFIED.name())) getStyleClass().add("diff-modified");
                }
            }
        });

        TableColumn<ItemDiff, String> srcCol = new TableColumn<>("Source");
        srcCol.setPrefWidth(180);
        srcCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getSourceDetail()));

        TableColumn<ItemDiff, String> tgtCol = new TableColumn<>("Target");
        tgtCol.setPrefWidth(180);
        tgtCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getTargetDetail()));

        diffTable.getColumns().addAll(typeCol, tableCol, nameCol, statusCol, srcCol, tgtCol);

        migrationSqlArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12.5px;");
        Button executeBtn = new Button("Apply Reviewed Migration SQL to Target...");
        executeBtn.getStyleClass().add("danger-btn");
        executeBtn.setOnAction(e -> applyMigrationSql());
        HBox sqlBar = new HBox(8, new Label("Generated Migration SQL (Review & Edit before execution):"), executeBtn);
        sqlBar.setAlignment(Pos.CENTER_LEFT);

        VBox sqlPane = new VBox(6, sqlBar, migrationSqlArea);
        VBox.setVgrow(migrationSqlArea, Priority.ALWAYS);

        SplitPane split = new SplitPane(diffTable, sqlPane);
        split.setOrientation(Orientation.VERTICAL);
        split.setDividerPositions(0.5);
        VBox.setVgrow(split, Priority.ALWAYS);
        getChildren().add(split);
    }

    public void refreshActiveConnections() {
        Collection<ActiveConnectionSession> sessions = context.getConnectionManager().getActiveSessions();
        sourceConnBox.setItems(FXCollections.observableArrayList(sessions));
        targetConnBox.setItems(FXCollections.observableArrayList(sessions));
        if (!sessions.isEmpty()) {
            if (sourceConnBox.getValue() == null) sourceConnBox.getSelectionModel().select(0);
            if (targetConnBox.getValue() == null) {
                targetConnBox.getSelectionModel().select(Math.min(1, sessions.size() - 1));
            }
        }
    }

    private void runCompare() {
        ActiveConnectionSession src = sourceConnBox.getValue();
        ActiveConnectionSession tgt = targetConnBox.getValue();
        if (src == null || tgt == null) {
            new Alert(Alert.AlertType.WARNING, "Connect and select both Source and Target connections.", ButtonType.OK).showAndWait();
            return;
        }
        String srcSchema = sourceSchemaField.getText();
        String tgtSchema = targetSchemaField.getText();
        summaryLabel.setText("Comparing schemas...");

        context.getBackgroundExecutor().submit(() -> {
            try {
                SchemaDiffResult result = context.getSchemaComparisonService().compare(
                        src, src.getActiveDatabase(), srcSchema,
                        tgt, tgt.getActiveDatabase(), tgtSchema);
                Platform.runLater(() -> {
                    diffTable.setItems(FXCollections.observableArrayList(result.getDifferences()));
                    migrationSqlArea.setText(result.getFullMigrationScript());
                    long diffCount = result.getDifferences().stream()
                            .filter(d -> d.getStatus() != DiffStatus.IDENTICAL).count();
                    summaryLabel.setText("Comparison complete: " + diffCount + " difference(s) across "
                            + result.getDifferences().size() + " item(s).");
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    summaryLabel.setText("Comparison failed.");
                    new Alert(Alert.AlertType.ERROR, "Schema comparison failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
                });
            }
        });
    }

    private void applyMigrationSql() {
        ActiveConnectionSession tgt = targetConnBox.getValue();
        String sql = migrationSqlArea.getText();
        if (tgt == null || sql == null || sql.isBlank()) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Execute the reviewed migration SQL against target connection '"
                        + tgt.getProfile().getName() + "'?\n\nThis modifies the target database schema.",
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm Migration Execution");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }

        context.getBackgroundExecutor().submit(() -> {
            QueryExecutionResult res = context.getQueryExecutionService().executeSql(
                    tgt, sql, context.getSettings().getQueryTimeoutSeconds(), 100);
            context.getAuditHistoryRepository().recordMigration(
                    sourceConnBox.getValue() != null ? sourceConnBox.getValue().getProfile().getName() : "Source",
                    tgt.getProfile().getName(),
                    sql, res.isSuccess(), res.isSuccess() ? "APPLIED" : "FAILED");
            Platform.runLater(() -> {
                if (res.isSuccess()) {
                    new Alert(Alert.AlertType.INFORMATION, "Migration SQL applied to target.", ButtonType.OK).showAndWait();
                    runCompare();
                } else {
                    new Alert(Alert.AlertType.ERROR, "Migration failed: " + res.getErrorMessage(), ButtonType.OK).showAndWait();
                }
            });
        });
    }
}
