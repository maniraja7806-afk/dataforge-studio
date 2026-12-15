package com.dataforge.studio.importer;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import com.dataforge.studio.service.DataForgeContext;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.ComboBoxTableCell;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive Import Studio dialog for CSV, JSON, and SQL script imports
 * with mandatory preview, column mapping, batching, and transaction control.
 */
public class ImportWizardDialog extends Dialog<Boolean> {

    public static class MappingRow {
        final SimpleStringProperty sourceCol = new SimpleStringProperty();
        final SimpleStringProperty targetCol = new SimpleStringProperty();

        MappingRow(String src, String tgt) {
            sourceCol.set(src);
            targetCol.set(tgt);
        }
    }

    private final DataForgeContext context;
    private final ActiveConnectionSession session;
    private final Runnable onCompleted;

    private final ComboBox<String> formatBox = new ComboBox<>();
    private final TextField fileField = new TextField();
    private final ComboBox<String> targetTableBox = new ComboBox<>();
    private final ComboBox<String> delimiterBox = new ComboBox<>();
    private final ComboBox<String> encodingBox = new ComboBox<>();
    private final CheckBox hasHeaderCheck = new CheckBox("First row is header");
    private final TextField nullMarkerField = new TextField("NULL");
    private final Spinner<Integer> batchSpinner = new Spinner<>(10, 10000, 250, 50);
    private final CheckBox transactionCheck = new CheckBox("Wrap import in transaction");

    private final TableView<ObservableList<String>> previewTable = new TableView<>();
    private final TableView<MappingRow> mappingTable = new TableView<>();
    private final TextArea sqlScriptPreview = new TextArea();
    private final Label statusLabel = new Label("Choose a file and click Preview before importing.");
    private boolean previewed = false;

    public ImportWizardDialog(DataForgeContext context, ActiveConnectionSession session,
                              String preselectedTable, Runnable onCompleted) {
        this.context = context;
        this.session = session;
        this.onCompleted = onCompleted;

        setTitle("Import Data Studio — " + session.getProfile().getName());
        setResizable(true);
        getDialogPane().setPrefSize(860, 640);
        getDialogPane().getButtonTypes().addAll(ButtonType.CLOSE);

        buildContent(preselectedTable);
    }

    private void buildContent(String preselectedTable) {
        VBox root = new VBox(10);
        root.setPadding(new Insets(12));

        formatBox.getItems().addAll("CSV", "JSON", "SQL Script");
        formatBox.setValue("CSV");
        formatBox.valueProperty().addListener((o, a, b) -> {
            previewed = false;
            updateModeVisibility();
        });

        fileField.setPrefWidth(360);
        Button browseBtn = new Button("Browse...");
        browseBtn.setOnAction(e -> chooseFile());

        try {
            List<DatabaseObject> tables = context.getMetadataService().getTables(
                    session, session.getActiveDatabase(), session.getActiveSchema());
            tables.forEach(t -> targetTableBox.getItems().add(t.getName()));
            if (preselectedTable != null && targetTableBox.getItems().contains(preselectedTable)) {
                targetTableBox.setValue(preselectedTable);
            } else if (!targetTableBox.getItems().isEmpty()) {
                targetTableBox.getSelectionModel().selectFirst();
            }
        } catch (Exception ignored) {
        }
        targetTableBox.valueProperty().addListener((o, a, b) -> refreshTargetColumns());

        delimiterBox.getItems().addAll(",", ";", "\\t (Tab)", "|");
        delimiterBox.setValue(",");
        encodingBox.getItems().addAll("UTF-8", "ISO-8859-1", "UTF-16");
        encodingBox.setValue("UTF-8");
        hasHeaderCheck.setSelected(true);
        transactionCheck.setSelected(true);

        GridPane opts = new GridPane();
        opts.setHgap(10);
        opts.setVgap(8);
        opts.add(new Label("Format:"), 0, 0);
        opts.add(formatBox, 1, 0);
        opts.add(new Label("Source File:"), 2, 0);
        opts.add(new HBox(6, fileField, browseBtn), 3, 0);

        opts.add(new Label("Target Table:"), 0, 1);
        opts.add(targetTableBox, 1, 1);
        opts.add(new Label("Delimiter / Encoding:"), 2, 1);
        opts.add(new HBox(8, delimiterBox, encodingBox, hasHeaderCheck), 3, 1);

        opts.add(new Label("Null Marker:"), 0, 2);
        opts.add(nullMarkerField, 1, 2);
        opts.add(new Label("Batch Size:"), 2, 2);
        opts.add(new HBox(10, batchSpinner, transactionCheck), 3, 2);

        Button previewBtn = new Button("Preview File");
        previewBtn.getStyleClass().add("primary-btn");
        previewBtn.setOnAction(e -> previewFile());

        Button importBtn = new Button("Execute Import");
        importBtn.getStyleClass().add("success-btn");
        importBtn.setOnAction(e -> executeImport());

        HBox actionBar = new HBox(10, previewBtn, importBtn, statusLabel);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        buildMappingTable();
        previewTable.setPrefHeight(220);
        sqlScriptPreview.setEditable(false);
        sqlScriptPreview.setStyle("-fx-font-family: 'Consolas', monospace;");
        VBox.setVgrow(previewTable, Priority.ALWAYS);
        VBox.setVgrow(sqlScriptPreview, Priority.ALWAYS);

        root.getChildren().addAll(opts, actionBar,
                new Label("Preview:"), previewTable, sqlScriptPreview,
                new Label("Column Mapping (Source -> Target):"), mappingTable);

        updateModeVisibility();
        getDialogPane().setContent(root);
    }

    private void buildMappingTable() {
        mappingTable.setEditable(true);
        mappingTable.setPrefHeight(160);

        TableColumn<MappingRow, String> srcCol = new TableColumn<>("Source Column");
        srcCol.setPrefWidth(250);
        srcCol.setCellValueFactory(p -> p.getValue().sourceCol);

        TableColumn<MappingRow, String> tgtCol = new TableColumn<>("Target Table Column (blank to skip)");
        tgtCol.setPrefWidth(280);
        tgtCol.setCellValueFactory(p -> p.getValue().targetCol);
        mappingTable.getColumns().addAll(srcCol, tgtCol);
    }

    private void refreshTargetColumns() {
        String tbl = targetTableBox.getValue();
        if (tbl == null || mappingTable.getColumns().size() < 2) return;
        try {
            TableMetadata meta = context.getMetadataService().inspectTable(
                    session, session.getActiveDatabase(), session.getActiveSchema(), tbl);
            ObservableList<String> colNames = FXCollections.observableArrayList("");
            meta.getColumns().stream().map(ColumnMetadata::getName).forEach(colNames::add);
            @SuppressWarnings("unchecked")
            TableColumn<MappingRow, String> tgtCol = (TableColumn<MappingRow, String>) mappingTable.getColumns().get(1);
            tgtCol.setCellFactory(ComboBoxTableCell.forTableColumn(colNames));
            tgtCol.setOnEditCommit(e -> e.getRowValue().targetCol.set(e.getNewValue()));
        } catch (Exception ignored) {
        }
    }

    private void updateModeVisibility() {
        boolean isSql = "SQL Script".equals(formatBox.getValue());
        previewTable.setVisible(!isSql);
        previewTable.setManaged(!isSql);
        mappingTable.setVisible(!isSql);
        mappingTable.setManaged(!isSql);
        sqlScriptPreview.setVisible(isSql);
        sqlScriptPreview.setManaged(isSql);
    }

    private void chooseFile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Select File to Import");
        File chosen = fc.showOpenDialog(getDialogPane().getScene().getWindow());
        if (chosen != null) {
            fileField.setText(chosen.getAbsolutePath());
            String lower = chosen.getName().toLowerCase();
            if (lower.endsWith(".json")) formatBox.setValue("JSON");
            else if (lower.endsWith(".sql")) formatBox.setValue("SQL Script");
            else formatBox.setValue("CSV");
            previewFile();
        }
    }

    private void previewFile() {
        if (fileField.getText().isBlank()) return;
        Path path = Path.of(fileField.getText().trim());
        if (!Files.exists(path)) {
            statusLabel.setText("File does not exist.");
            return;
        }
        try {
            String fmt = formatBox.getValue();
            if ("SQL Script".equals(fmt)) {
                String sql = Files.readString(path, Charset.forName(encodingBox.getValue()));
                List<String> stmts = context.getSqlAnalysisService().splitStatements(sql);
                long destructive = stmts.stream()
                        .filter(s -> context.getSqlAnalysisService().inspect(s).destructive()).count();
                sqlScriptPreview.setText(sql.length() > 20000 ? sql.substring(0, 20000) + "\n... (truncated preview)" : sql);
                statusLabel.setText("SQL Preview: " + stmts.size() + " statement(s), "
                        + destructive + " potentially destructive statement(s). Review before executing.");
                previewed = true;
                return;
            }

            DataImportService.ImportPreview prev = "JSON".equals(fmt)
                    ? context.getDataImportService().previewJson(path, 25)
                    : context.getDataImportService().previewCsv(
                    path, resolveDelimiter(), hasHeaderCheck.isSelected(),
                    Charset.forName(encodingBox.getValue()), 25);

            previewTable.getColumns().clear();
            for (int i = 0; i < prev.sourceColumns().size(); i++) {
                final int idx = i;
                TableColumn<ObservableList<String>, String> c = new TableColumn<>(prev.sourceColumns().get(i));
                c.setPrefWidth(130);
                c.setCellValueFactory(p -> new SimpleStringProperty(
                        idx < p.getValue().size() ? p.getValue().get(idx) : ""));
                previewTable.getColumns().add(c);
            }
            ObservableList<ObservableList<String>> rows = FXCollections.observableArrayList();
            for (List<String> r : prev.sampleRows()) {
                rows.add(FXCollections.observableArrayList(r));
            }
            previewTable.setItems(rows);

            List<String> targetCols = getTargetColumnNames();
            mappingTable.getItems().clear();
            for (String src : prev.sourceColumns()) {
                String match = targetCols.stream()
                        .filter(t -> t.equalsIgnoreCase(src))
                        .findFirst().orElse("");
                mappingTable.getItems().add(new MappingRow(src, match));
            }
            refreshTargetColumns();
            statusLabel.setText("Preview loaded: " + prev.estimatedRows() + " record(s) detected.");
            previewed = true;
        } catch (Exception ex) {
            statusLabel.setText("Preview error: " + ex.getMessage());
        }
    }

    private void executeImport() {
        if (!previewed) {
            new Alert(Alert.AlertType.WARNING, "Please preview the import file before executing.", ButtonType.OK).showAndWait();
            return;
        }
        Path path = Path.of(fileField.getText().trim());
        String fmt = formatBox.getValue();

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Proceed with importing '" + path.getFileName() + "' into '" + session.getProfile().getName() + "'?",
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm Import");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }

        try {
            if ("SQL Script".equals(fmt)) {
                String sql = Files.readString(path, Charset.forName(encodingBox.getValue()));
                QueryExecutionResult res = context.getQueryExecutionService().executeSql(
                        session, sql, context.getSettings().getQueryTimeoutSeconds(), 100);
                if (res.isSuccess()) {
                    new Alert(Alert.AlertType.INFORMATION,
                            "SQL script executed in " + res.getDurationMs() + " ms. Rows affected: " + res.getTotalRowsAffected(),
                            ButtonType.OK).showAndWait();
                } else {
                    new Alert(Alert.AlertType.ERROR, "SQL script error: " + res.getErrorMessage(), ButtonType.OK).showAndWait();
                }
            } else {
                String table = targetTableBox.getValue();
                Map<String, String> mapping = new LinkedHashMap<>();
                for (MappingRow r : mappingTable.getItems()) {
                    if (r.targetCol.get() != null && !r.targetCol.get().isBlank()) {
                        mapping.put(r.sourceCol.get(), r.targetCol.get());
                    }
                }
                DataImportService.ImportReport report = "JSON".equals(fmt)
                        ? context.getDataImportService().importJson(
                        session, path, session.getActiveSchema(), table, mapping,
                        batchSpinner.getValue(), transactionCheck.isSelected())
                        : context.getDataImportService().importCsv(
                        session, path, session.getActiveSchema(), table,
                        resolveDelimiter(), hasHeaderCheck.isSelected(),
                        Charset.forName(encodingBox.getValue()), nullMarkerField.getText(),
                        mapping, batchSpinner.getValue(), transactionCheck.isSelected());

                StringBuilder msg = new StringBuilder();
                msg.append("Read: ").append(report.totalRead())
                        .append("\nInserted: ").append(report.insertedRows())
                        .append("\nFailed: ").append(report.failedRows());
                if (!report.errors().isEmpty()) {
                    msg.append("\n\nErrors:\n").append(String.join("\n", report.errors()));
                }
                new Alert(report.failedRows() == 0 ? Alert.AlertType.INFORMATION : Alert.AlertType.WARNING,
                        msg.toString(), ButtonType.OK).showAndWait();
            }
            if (onCompleted != null) onCompleted.run();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Import failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private List<String> getTargetColumnNames() {
        String tbl = targetTableBox.getValue();
        if (tbl == null) return List.of();
        try {
            return context.getMetadataService().inspectTable(
                            session, session.getActiveDatabase(), session.getActiveSchema(), tbl)
                    .getColumns().stream().map(ColumnMetadata::getName).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private char resolveDelimiter() {
        String val = delimiterBox.getValue();
        if (val == null || val.isEmpty()) return ',';
        if (val.startsWith("\\t")) return '\t';
        return val.charAt(0);
    }
}
