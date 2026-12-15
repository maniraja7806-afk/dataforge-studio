package com.dataforge.studio.table;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.QueryExecutionResult.ResultGrid;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TablePosition;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Full database table data viewer and record manager using parameterized PreparedStatements.
 */
public class TableDataPane extends VBox {

    private final DataForgeContext context;
    private final ActiveConnectionSession session;
    private final String schema;
    private final String tableName;

    private final TextField filterField = new TextField();
    private final TextField sortField = new TextField();
    private final ComboBox<Integer> pageSizeBox = new ComboBox<>();
    private final Label statusLabel = new Label();
    private final TableView<ObservableList<Object>> tableView = new TableView<>();

    private TableMetadata tableMetadata;
    private int currentPage = 0;

    public TableDataPane(DataForgeContext context, ActiveConnectionSession session, String schema, String tableName) {
        this.context = context;
        this.session = session;
        this.schema = schema;
        this.tableName = tableName;

        setSpacing(6);
        setPadding(new Insets(6));
        buildToolbar();
        buildTable();
        refreshData();
    }

    private void buildToolbar() {
        HBox bar = new HBox(8);
        bar.setAlignment(Pos.CENTER_LEFT);

        filterField.setPromptText("WHERE filter (e.g. status = 'active')");
        filterField.setPrefWidth(220);
        filterField.setOnAction(e -> {
            currentPage = 0;
            refreshData();
        });

        sortField.setPromptText("ORDER BY (e.g. id DESC)");
        sortField.setPrefWidth(160);
        sortField.setOnAction(e -> refreshData());

        pageSizeBox.getItems().addAll(50, 100, 250, 500);
        pageSizeBox.setValue(100);
        pageSizeBox.valueProperty().addListener((o, a, b) -> {
            currentPage = 0;
            refreshData();
        });

        Button refreshBtn = new Button("Refresh");
        refreshBtn.setOnAction(e -> refreshData());

        Button insertBtn = new Button("+ Insert Row");
        insertBtn.getStyleClass().add("primary-btn");
        insertBtn.setOnAction(e -> openInsertDialog(null));

        Button dupBtn = new Button("Duplicate");
        dupBtn.setOnAction(e -> duplicateSelectedRow());

        Button deleteBtn = new Button("Delete Selected");
        deleteBtn.getStyleClass().add("danger-btn");
        deleteBtn.setOnAction(e -> deleteSelectedRows());

        Button prevBtn = new Button("Prev");
        prevBtn.setOnAction(e -> {
            if (currentPage > 0) {
                currentPage--;
                refreshData();
            }
        });
        Button nextBtn = new Button("Next");
        nextBtn.setOnAction(e -> {
            currentPage++;
            refreshData();
        });

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        bar.getChildren().addAll(
                new Label("Filter:"), filterField,
                new Label("Sort:"), sortField,
                refreshBtn,
                insertBtn, dupBtn, deleteBtn,
                spacer,
                pageSizeBox, prevBtn, nextBtn, statusLabel
        );
        getChildren().add(bar);
    }

    private void buildTable() {
        tableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        tableView.getSelectionModel().setCellSelectionEnabled(true);
        VBox.setVgrow(tableView, Priority.ALWAYS);

        tableView.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                editSelectedCell();
            }
        });

        ContextMenu ctx = new ContextMenu();
        MenuItem editItem = new MenuItem("Edit Cell Value...");
        editItem.setOnAction(e -> editSelectedCell());
        MenuItem copyItem = new MenuItem("Copy Cell Value");
        copyItem.setOnAction(e -> copySelectedCell());
        MenuItem dupItem = new MenuItem("Duplicate Row...");
        dupItem.setOnAction(e -> duplicateSelectedRow());
        MenuItem delItem = new MenuItem("Delete Selected Row(s)...");
        delItem.setOnAction(e -> deleteSelectedRows());
        ctx.getItems().addAll(editItem, copyItem, dupItem, delItem);
        tableView.setContextMenu(ctx);

        getChildren().add(tableView);
    }

    public void refreshData() {
        int limit = pageSizeBox.getValue() == null ? 100 : pageSizeBox.getValue();
        int offset = currentPage * limit;
        String where = filterField.getText();
        String orderBy = sortField.getText();

        statusLabel.setText("Loading...");
        context.getBackgroundExecutor().submit(() -> {
            try {
                TableMetadata meta = context.getMetadataService().inspectTable(
                        session, session.getActiveDatabase(), schema, tableName);
                String sql = session.getDialect().buildSelectPageSql(schema, tableName, where, orderBy, limit, offset);
                ResultGrid grid = context.getQueryExecutionService().executePreparedQuery(session, sql, List.of(), limit);
                Platform.runLater(() -> renderGrid(meta, grid));
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    statusLabel.setText("Error");
                    new Alert(Alert.AlertType.ERROR, "Failed to load table rows: " + ex.getMessage(), ButtonType.OK).showAndWait();
                });
            }
        });
    }

    private void renderGrid(TableMetadata meta, ResultGrid grid) {
        this.tableMetadata = meta;
        tableView.getColumns().clear();

        List<String> names = grid.getColumnNames();
        for (int i = 0; i < names.size(); i++) {
            final int colIdx = i;
            String colName = names.get(i);
            boolean isPk = meta.getPrimaryKeyColumns().stream().anyMatch(p -> p.equalsIgnoreCase(colName));
            String title = isPk ? "PK " + colName : colName;

            TableColumn<ObservableList<Object>, Object> col = new TableColumn<>(title);
            col.setPrefWidth(Math.max(115, title.length() * 9 + 24));
            col.setCellValueFactory(p -> new SimpleObjectProperty<>(
                    colIdx < p.getValue().size() ? p.getValue().get(colIdx) : null));
            col.setCellFactory(tc -> new TableCell<>() {
                @Override
                protected void updateItem(Object item, boolean empty) {
                    super.updateItem(item, empty);
                    getStyleClass().remove("null-cell-text");
                    if (empty) {
                        setText(null);
                    } else if (item == null) {
                        setText("<NULL>");
                        getStyleClass().add("null-cell-text");
                    } else {
                        setText(String.valueOf(item));
                    }
                }
            });
            tableView.getColumns().add(col);
        }

        ObservableList<ObservableList<Object>> rows = FXCollections.observableArrayList();
        for (List<Object> r : grid.getRows()) {
            rows.add(FXCollections.observableArrayList(r));
        }
        tableView.setItems(rows);
        statusLabel.setText("Page " + (currentPage + 1) + " • " + rows.size() + " row(s)");
    }

    private void editSelectedCell() {
        if (tableMetadata == null || tableMetadata.getPrimaryKeyColumns().isEmpty()) {
            new Alert(Alert.AlertType.INFORMATION,
                    "This table has no primary key; inline editing is disabled to prevent unintended multi-row updates.",
                    ButtonType.OK).showAndWait();
            return;
        }
        @SuppressWarnings("rawtypes")
        List<TablePosition> cells = new ArrayList<>(tableView.getSelectionModel().getSelectedCells());
        if (cells.isEmpty()) return;
        TablePosition<?, ?> pos = cells.get(0);
        int colIdx = pos.getColumn();
        if (colIdx < 0 || colIdx >= tableMetadata.getColumns().size()) return;

        String colName = tableMetadata.getColumns().get(colIdx).getName();
        ObservableList<Object> row = tableView.getItems().get(pos.getRow());
        Object oldVal = colIdx < row.size() ? row.get(colIdx) : null;

        TextInputDialog dlg = new TextInputDialog(oldVal == null ? "" : String.valueOf(oldVal));
        dlg.setTitle("Edit Cell");
        dlg.setHeaderText("Edit " + tableName + "." + colName + " (type NULL for SQL NULL)");
        Optional<String> res = dlg.showAndWait();
        if (res.isEmpty()) return;
        Object newVal = "NULL".equals(res.get()) ? null : res.get();

        Map<String, Object> pks = extractPkMap(row);
        try {
            context.getQueryExecutionService().updateSingleCell(session, schema, tableName, colName, newVal, pks);
            row.set(colIdx, newVal);
            tableView.refresh();
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Update failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void openInsertDialog(ObservableList<Object> templateRow) {
        if (tableMetadata == null || tableMetadata.getColumns().isEmpty()) return;

        Dialog<Map<String, Object>> dlg = new Dialog<>();
        dlg.setTitle(templateRow == null ? "Insert Row into " + tableName : "Duplicate Row in " + tableName);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.setPadding(new Insets(12));

        List<ColumnMetadata> cols = tableMetadata.getColumns();
        List<TextField> inputs = new ArrayList<>();
        for (int i = 0; i < cols.size(); i++) {
            ColumnMetadata col = cols.get(i);
            String labelText = col.getName() + " (" + col.getFormattedType() + ")"
                    + (col.isAutoIncrement() ? " [AUTO]" : "");
            grid.add(new Label(labelText), 0, i);

            TextField tf = new TextField();
            if (templateRow != null && i < templateRow.size() && !col.isAutoIncrement()) {
                Object val = templateRow.get(i);
                tf.setText(val == null ? "" : String.valueOf(val));
            } else if (col.isAutoIncrement()) {
                tf.setPromptText("(auto-generated if blank)");
            } else if (col.isNullable()) {
                tf.setPromptText("NULL if blank or 'NULL'");
            }
            tf.setPrefWidth(260);
            grid.add(tf, 1, i);
            inputs.add(tf);
        }

        dlg.getDialogPane().setContent(grid);
        dlg.setResultConverter(btn -> {
            if (btn != ButtonType.OK) return null;
            Map<String, Object> values = new LinkedHashMap<>();
            for (int i = 0; i < cols.size(); i++) {
                ColumnMetadata col = cols.get(i);
                String text = inputs.get(i).getText();
                if (col.isAutoIncrement() && (text == null || text.isBlank())) {
                    continue;
                }
                if ("NULL".equals(text) || (text.isEmpty() && col.isNullable())) {
                    values.put(col.getName(), null);
                } else {
                    values.put(col.getName(), text);
                }
            }
            return values;
        });

        Optional<Map<String, Object>> result = dlg.showAndWait();
        if (result.isEmpty() || result.get().isEmpty()) return;

        Map<String, Object> values = result.get();
        String colNames = values.keySet().stream()
                .map(session.getEngine()::quoteIdentifier)
                .collect(Collectors.joining(", "));
        String placeholders = values.keySet().stream().map(c -> "?").collect(Collectors.joining(", "));
        String sql = "INSERT INTO " + session.getDialect().qualifyTable(schema, tableName)
                + " (" + colNames + ") VALUES (" + placeholders + ")";

        try {
            context.getQueryExecutionService().executePreparedUpdate(session, sql, new ArrayList<>(values.values()));
            refreshData();
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Insert failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void duplicateSelectedRow() {
        ObservableList<Object> row = tableView.getSelectionModel().getSelectedItem();
        if (row != null) {
            openInsertDialog(row);
        }
    }

    private void deleteSelectedRows() {
        if (tableMetadata == null || tableMetadata.getPrimaryKeyColumns().isEmpty()) {
            new Alert(Alert.AlertType.WARNING,
                    "Deleting selected rows requires a primary key on the table.", ButtonType.OK).showAndWait();
            return;
        }
        List<Integer> selectedRowIndices = tableView.getSelectionModel().getSelectedCells().stream()
                .map(TablePosition::getRow)
                .distinct()
                .toList();
        if (selectedRowIndices.isEmpty()) return;

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete " + selectedRowIndices.size() + " selected row(s) from " + tableName + "?",
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm Delete");
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        try {
            for (int rowIdx : selectedRowIndices) {
                ObservableList<Object> row = tableView.getItems().get(rowIdx);
                Map<String, Object> pks = extractPkMap(row);
                StringBuilder where = new StringBuilder();
                List<Object> params = new ArrayList<>();
                int i = 0;
                for (Map.Entry<String, Object> pk : pks.entrySet()) {
                    if (i++ > 0) where.append(" AND ");
                    where.append(session.getEngine().quoteIdentifier(pk.getKey())).append(" = ?");
                    params.add(pk.getValue());
                }
                String sql = "DELETE FROM " + session.getDialect().qualifyTable(schema, tableName) + " WHERE " + where;
                context.getQueryExecutionService().executePreparedUpdate(session, sql, params);
            }
            refreshData();
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Delete failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private Map<String, Object> extractPkMap(ObservableList<Object> row) {
        Map<String, Object> pks = new LinkedHashMap<>();
        List<ColumnMetadata> cols = tableMetadata.getColumns();
        for (String pkName : tableMetadata.getPrimaryKeyColumns()) {
            for (int i = 0; i < cols.size(); i++) {
                if (cols.get(i).getName().equalsIgnoreCase(pkName)) {
                    pks.put(pkName, i < row.size() ? row.get(i) : null);
                }
            }
        }
        return pks;
    }

    private void copySelectedCell() {
        @SuppressWarnings("rawtypes")
        List<TablePosition> cells = new ArrayList<>(tableView.getSelectionModel().getSelectedCells());
        if (cells.isEmpty()) return;
        TablePosition<?, ?> pos = cells.get(0);
        Object val = tableView.getItems().get(pos.getRow()).get(pos.getColumn());
        ClipboardContent cc = new ClipboardContent();
        cc.putString(val == null ? "" : String.valueOf(val));
        Clipboard.getSystemClipboard().setContent(cc);
    }
}
