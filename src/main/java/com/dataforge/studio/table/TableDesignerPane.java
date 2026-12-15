package com.dataforge.studio.table;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConstraintMetadata;
import com.dataforge.studio.model.ForeignKeyMetadata;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.service.DataForgeContext;
import javafx.beans.property.SimpleBooleanProperty;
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
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.cell.ComboBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Visual Table Designer for creating new tables or modifying existing table structure,
 * generating engine-specific DDL for user review prior to execution.
 */
public class TableDesignerPane extends VBox {

    public static class ColumnRow {
        final SimpleStringProperty name = new SimpleStringProperty("col_name");
        final SimpleStringProperty dataType = new SimpleStringProperty("VARCHAR(120)");
        final SimpleStringProperty lengthPrecision = new SimpleStringProperty("");
        final SimpleStringProperty defaultValue = new SimpleStringProperty("");
        final SimpleBooleanProperty nullable = new SimpleBooleanProperty(true);
        final SimpleBooleanProperty primaryKey = new SimpleBooleanProperty(false);
        final SimpleBooleanProperty unique = new SimpleBooleanProperty(false);
        final SimpleBooleanProperty autoIncrement = new SimpleBooleanProperty(false);
    }

    public static class ForeignKeyRow {
        final SimpleStringProperty name = new SimpleStringProperty("fk_name");
        final SimpleStringProperty sourceColumn = new SimpleStringProperty("");
        final SimpleStringProperty targetTable = new SimpleStringProperty("");
        final SimpleStringProperty targetColumn = new SimpleStringProperty("id");
        final SimpleStringProperty onDelete = new SimpleStringProperty("NO ACTION");
    }

    private final DataForgeContext context;
    private final ActiveConnectionSession session;
    private final boolean editExistingMode;
    private final Runnable onSchemaChanged;

    private final TextField schemaField = new TextField();
    private final TextField tableNameField = new TextField("new_table");
    private final TextField checkExprField = new TextField();
    private final ObservableList<ColumnRow> columnRows = FXCollections.observableArrayList();
    private final ObservableList<ForeignKeyRow> fkRows = FXCollections.observableArrayList();
    private final TextArea sqlPreviewArea = new TextArea();
    private TableMetadata originalMetadata;

    public TableDesignerPane(DataForgeContext context,
                             ActiveConnectionSession session,
                             TableMetadata existingTable,
                             Runnable onSchemaChanged) {
        this.context = context;
        this.session = session;
        this.originalMetadata = existingTable;
        this.editExistingMode = existingTable != null;
        this.onSchemaChanged = onSchemaChanged;

        setSpacing(8);
        setPadding(new Insets(10));
        buildHeader();
        buildTabs();
        buildPreviewAndActions();

        if (existingTable != null) {
            loadExisting(existingTable);
        } else {
            schemaField.setText(session.getActiveSchema() == null ? "" : session.getActiveSchema());
            ColumnRow idCol = new ColumnRow();
            idCol.name.set("id");
            idCol.dataType.set("INTEGER");
            idCol.nullable.set(false);
            idCol.primaryKey.set(true);
            idCol.autoIncrement.set(true);
            columnRows.add(idCol);
        }
        refreshSqlPreview();
    }

    private void buildHeader() {
        GridPane gp = new GridPane();
        gp.setHgap(10);
        gp.setVgap(6);

        gp.add(new Label("Schema:"), 0, 0);
        schemaField.setPrefWidth(160);
        schemaField.setDisable(!session.getEngine().isSupportsSchemas());
        schemaField.textProperty().addListener((o, a, b) -> refreshSqlPreview());
        gp.add(schemaField, 1, 0);

        gp.add(new Label("Table Name:"), 2, 0);
        tableNameField.setPrefWidth(220);
        tableNameField.setDisable(editExistingMode);
        tableNameField.textProperty().addListener((o, a, b) -> refreshSqlPreview());
        gp.add(tableNameField, 3, 0);

        gp.add(new Label("Engine:"), 4, 0);
        Label engineLbl = new Label(session.getEngine().getDisplayName());
        engineLbl.getStyleClass().add("brand-badge");
        gp.add(engineLbl, 5, 0);

        getChildren().add(gp);
    }

    private void buildTabs() {
        TabPane tabs = new TabPane();
        VBox.setVgrow(tabs, Priority.ALWAYS);

        // Columns tab
        TableView<ColumnRow> colTable = buildColumnsTable();
        Button addColBtn = new Button("+ Add Column");
        addColBtn.setOnAction(e -> {
            ColumnRow r = new ColumnRow();
            r.name.set("column_" + (columnRows.size() + 1));
            columnRows.add(r);
            refreshSqlPreview();
        });
        Button removeColBtn = new Button("Remove Selected");
        removeColBtn.setOnAction(e -> {
            ColumnRow sel = colTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                columnRows.remove(sel);
                refreshSqlPreview();
            }
        });
        HBox colBar = new HBox(8, addColBtn, removeColBtn);
        colBar.setPadding(new Insets(4, 0, 4, 0));
        VBox colBox = new VBox(4, colBar, colTable);
        VBox.setVgrow(colTable, Priority.ALWAYS);

        // Foreign keys tab
        TableView<ForeignKeyRow> fkTable = buildForeignKeysTable();
        Button addFkBtn = new Button("+ Add Foreign Key");
        addFkBtn.setOnAction(e -> {
            fkRows.add(new ForeignKeyRow());
            refreshSqlPreview();
        });
        Button removeFkBtn = new Button("Remove FK");
        removeFkBtn.setOnAction(e -> {
            ForeignKeyRow sel = fkTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                fkRows.remove(sel);
                refreshSqlPreview();
            }
        });
        HBox fkBar = new HBox(8, addFkBtn, removeFkBtn);
        fkBar.setPadding(new Insets(4, 0, 4, 0));
        VBox fkBox = new VBox(4, fkBar, fkTable);
        VBox.setVgrow(fkTable, Priority.ALWAYS);

        // Check constraint tab
        VBox checkBox = new VBox(8,
                new Label("Table CHECK Constraint Expression (optional, e.g. price >= 0):"),
                checkExprField);
        checkBox.setPadding(new Insets(10));
        checkExprField.textProperty().addListener((o, a, b) -> refreshSqlPreview());

        Tab cTab = new Tab("Columns", colBox);
        cTab.setClosable(false);
        Tab fkTab = new Tab("Foreign Keys", fkBox);
        fkTab.setClosable(false);
        Tab chkTab = new Tab("Check Constraints", checkBox);
        chkTab.setClosable(false);
        tabs.getTabs().addAll(cTab, fkTab, chkTab);

        getChildren().add(tabs);
    }

    private TableView<ColumnRow> buildColumnsTable() {
        TableView<ColumnRow> tv = new TableView<>(columnRows);
        tv.setEditable(true);

        TableColumn<ColumnRow, String> nameCol = new TableColumn<>("Column Name");
        nameCol.setPrefWidth(150);
        nameCol.setCellValueFactory(p -> p.getValue().name);
        nameCol.setCellFactory(TextFieldTableCell.forTableColumn());
        nameCol.setOnEditCommit(e -> {
            e.getRowValue().name.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ColumnRow, String> typeCol = new TableColumn<>("Data Type");
        typeCol.setPrefWidth(150);
        typeCol.setCellValueFactory(p -> p.getValue().dataType);
        ObservableList<String> types = FXCollections.observableArrayList(session.getDialect().getCommonDataTypes());
        typeCol.setCellFactory(ComboBoxTableCell.forTableColumn(types));
        typeCol.setOnEditCommit(e -> {
            e.getRowValue().dataType.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ColumnRow, String> lenCol = new TableColumn<>("Length / Precision");
        lenCol.setPrefWidth(120);
        lenCol.setCellValueFactory(p -> p.getValue().lengthPrecision);
        lenCol.setCellFactory(TextFieldTableCell.forTableColumn());
        lenCol.setOnEditCommit(e -> {
            e.getRowValue().lengthPrecision.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ColumnRow, String> defCol = new TableColumn<>("Default");
        defCol.setPrefWidth(120);
        defCol.setCellValueFactory(p -> p.getValue().defaultValue);
        defCol.setCellFactory(TextFieldTableCell.forTableColumn());
        defCol.setOnEditCommit(e -> {
            e.getRowValue().defaultValue.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ColumnRow, Boolean> nullCol = new TableColumn<>("Nullable");
        nullCol.setPrefWidth(70);
        nullCol.setCellValueFactory(p -> {
            p.getValue().nullable.addListener((o, a, b) -> refreshSqlPreview());
            return p.getValue().nullable;
        });
        nullCol.setCellFactory(CheckBoxTableCell.forTableColumn(nullCol));

        TableColumn<ColumnRow, Boolean> pkCol = new TableColumn<>("PK");
        pkCol.setPrefWidth(55);
        pkCol.setCellValueFactory(p -> {
            p.getValue().primaryKey.addListener((o, a, b) -> refreshSqlPreview());
            return p.getValue().primaryKey;
        });
        pkCol.setCellFactory(CheckBoxTableCell.forTableColumn(pkCol));

        TableColumn<ColumnRow, Boolean> uniqCol = new TableColumn<>("Unique");
        uniqCol.setPrefWidth(65);
        uniqCol.setCellValueFactory(p -> {
            p.getValue().unique.addListener((o, a, b) -> refreshSqlPreview());
            return p.getValue().unique;
        });
        uniqCol.setCellFactory(CheckBoxTableCell.forTableColumn(uniqCol));

        TableColumn<ColumnRow, Boolean> autoCol = new TableColumn<>("Auto Inc");
        autoCol.setPrefWidth(75);
        autoCol.setCellValueFactory(p -> {
            p.getValue().autoIncrement.addListener((o, a, b) -> refreshSqlPreview());
            return p.getValue().autoIncrement;
        });
        autoCol.setCellFactory(CheckBoxTableCell.forTableColumn(autoCol));

        tv.getColumns().addAll(nameCol, typeCol, lenCol, defCol, nullCol, pkCol, uniqCol, autoCol);
        return tv;
    }

    private TableView<ForeignKeyRow> buildForeignKeysTable() {
        TableView<ForeignKeyRow> tv = new TableView<>(fkRows);
        tv.setEditable(true);

        TableColumn<ForeignKeyRow, String> nameCol = new TableColumn<>("Constraint Name");
        nameCol.setPrefWidth(150);
        nameCol.setCellValueFactory(p -> p.getValue().name);
        nameCol.setCellFactory(TextFieldTableCell.forTableColumn());
        nameCol.setOnEditCommit(e -> {
            e.getRowValue().name.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ForeignKeyRow, String> srcCol = new TableColumn<>("Source Column");
        srcCol.setPrefWidth(140);
        srcCol.setCellValueFactory(p -> p.getValue().sourceColumn);
        srcCol.setCellFactory(TextFieldTableCell.forTableColumn());
        srcCol.setOnEditCommit(e -> {
            e.getRowValue().sourceColumn.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ForeignKeyRow, String> tgtTbl = new TableColumn<>("Target Table");
        tgtTbl.setPrefWidth(140);
        tgtTbl.setCellValueFactory(p -> p.getValue().targetTable);
        tgtTbl.setCellFactory(TextFieldTableCell.forTableColumn());
        tgtTbl.setOnEditCommit(e -> {
            e.getRowValue().targetTable.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ForeignKeyRow, String> tgtCol = new TableColumn<>("Target Column");
        tgtCol.setPrefWidth(140);
        tgtCol.setCellValueFactory(p -> p.getValue().targetColumn);
        tgtCol.setCellFactory(TextFieldTableCell.forTableColumn());
        tgtCol.setOnEditCommit(e -> {
            e.getRowValue().targetColumn.set(e.getNewValue());
            refreshSqlPreview();
        });

        TableColumn<ForeignKeyRow, String> delCol = new TableColumn<>("ON DELETE");
        delCol.setPrefWidth(120);
        delCol.setCellValueFactory(p -> p.getValue().onDelete);
        delCol.setCellFactory(ComboBoxTableCell.forTableColumn("NO ACTION", "CASCADE", "SET NULL", "RESTRICT"));
        delCol.setOnEditCommit(e -> {
            e.getRowValue().onDelete.set(e.getNewValue());
            refreshSqlPreview();
        });

        tv.getColumns().addAll(nameCol, srcCol, tgtTbl, tgtCol, delCol);
        return tv;
    }

    private void buildPreviewAndActions() {
        Label previewLbl = new Label("Generated SQL Preview (review before applying):");
        sqlPreviewArea.setPrefRowCount(7);
        sqlPreviewArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px;");

        Button refreshBtn = new Button("Regenerate SQL");
        refreshBtn.setOnAction(e -> refreshSqlPreview());

        Button applyBtn = new Button(editExistingMode ? "Apply Schema Changes" : "Create Table");
        applyBtn.getStyleClass().add("success-btn");
        applyBtn.setOnAction(e -> applySql());

        HBox actions = new HBox(8, refreshBtn, applyBtn);
        actions.setAlignment(Pos.CENTER_RIGHT);

        getChildren().addAll(previewLbl, sqlPreviewArea, actions);
    }

    private void loadExisting(TableMetadata table) {
        schemaField.setText(table.getSchema() == null ? "" : table.getSchema());
        tableNameField.setText(table.getName());
        for (ColumnMetadata col : table.getColumns()) {
            ColumnRow r = new ColumnRow();
            r.name.set(col.getName());
            r.dataType.set(col.getFormattedType());
            r.defaultValue.set(col.getDefaultValue() == null ? "" : col.getDefaultValue());
            r.nullable.set(col.isNullable());
            r.primaryKey.set(col.isPrimaryKey());
            r.unique.set(col.isUnique());
            r.autoIncrement.set(col.isAutoIncrement());
            columnRows.add(r);
        }
        for (ForeignKeyMetadata fk : table.getForeignKeys()) {
            ForeignKeyRow r = new ForeignKeyRow();
            r.name.set(fk.getName() == null ? "" : fk.getName());
            r.sourceColumn.set(fk.getSourceColumn());
            r.targetTable.set(fk.getTargetTable());
            r.targetColumn.set(fk.getTargetColumn());
            r.onDelete.set(fk.getDeleteRule() == null ? "NO ACTION" : fk.getDeleteRule());
            fkRows.add(r);
        }
    }

    private void refreshSqlPreview() {
        if (editExistingMode && originalMetadata != null) {
            List<String> stmts = new ArrayList<>();
            List<String> origNames = originalMetadata.getColumns().stream()
                    .map(c -> c.getName().toLowerCase()).toList();
            for (ColumnRow row : columnRows) {
                if (!origNames.contains(row.name.get().toLowerCase())) {
                    stmts.add(session.getDialect().generateAddColumnSql(
                            schemaField.getText(), tableNameField.getText(), toColumnMeta(row)));
                }
            }
            List<String> curNames = columnRows.stream().map(r -> r.name.get().toLowerCase()).toList();
            for (ColumnMetadata orig : originalMetadata.getColumns()) {
                if (!curNames.contains(orig.getName().toLowerCase())) {
                    stmts.add(session.getDialect().generateDropColumnSql(
                            schemaField.getText(), tableNameField.getText(), orig.getName()));
                }
            }
            sqlPreviewArea.setText(stmts.isEmpty()
                    ? "-- Add or remove columns above to generate ALTER TABLE statements."
                    : String.join("\n", stmts));
            return;
        }

        TableMetadata meta = new TableMetadata();
        meta.setSchema(schemaField.getText());
        meta.setName(tableNameField.getText().isBlank() ? "new_table" : tableNameField.getText().trim());
        for (ColumnRow r : columnRows) {
            meta.getColumns().add(toColumnMeta(r));
        }
        for (ForeignKeyRow fk : fkRows) {
            if (!fk.sourceColumn.get().isBlank() && !fk.targetTable.get().isBlank()) {
                ForeignKeyMetadata fm = new ForeignKeyMetadata();
                fm.setName(fk.name.get());
                fm.setSourceColumn(fk.sourceColumn.get());
                fm.setTargetSchema(schemaField.getText());
                fm.setTargetTable(fk.targetTable.get());
                fm.setTargetColumn(fk.targetColumn.get());
                fm.setDeleteRule(fk.onDelete.get());
                meta.getForeignKeys().add(fm);
            }
        }
        if (!checkExprField.getText().isBlank()) {
            meta.getConstraints().add(new ConstraintMetadata(
                    "chk_" + meta.getName(), ConstraintMetadata.Kind.CHECK, checkExprField.getText().trim()));
        }
        sqlPreviewArea.setText(session.getDialect().generateCreateTableSql(meta));
    }

    private ColumnMetadata toColumnMeta(ColumnRow r) {
        ColumnMetadata cm = new ColumnMetadata();
        cm.setName(r.name.get());
        String baseType = r.dataType.get();
        String lp = r.lengthPrecision.get();
        if (lp != null && !lp.isBlank() && !baseType.contains("(")) {
            cm.setDataType(baseType + "(" + lp.trim() + ")");
        } else {
            cm.setDataType(baseType);
        }
        cm.setNullable(r.nullable.get());
        cm.setPrimaryKey(r.primaryKey.get());
        cm.setUnique(r.unique.get());
        cm.setAutoIncrement(r.autoIncrement.get());
        cm.setDefaultValue(r.defaultValue.get());
        return cm;
    }

    private void applySql() {
        String sql = sqlPreviewArea.getText();
        if (sql == null || sql.isBlank() || sql.trim().startsWith("-- Add or remove")) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Execute the following DDL on " + session.getProfile().getName() + "?\n\n" + sql,
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm DDL Execution");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }

        var result = context.getQueryExecutionService().executeSql(
                session, sql, context.getSettings().getQueryTimeoutSeconds(), 100);
        if (result.isSuccess()) {
            new Alert(Alert.AlertType.INFORMATION, "Schema changes applied successfully.", ButtonType.OK).showAndWait();
            if (onSchemaChanged != null) {
                onSchemaChanged.run();
            }
        } else {
            new Alert(Alert.AlertType.ERROR, "Failed to apply DDL: " + result.getErrorMessage(), ButtonType.OK).showAndWait();
        }
    }
}
