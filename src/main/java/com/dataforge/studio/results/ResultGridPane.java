package com.dataforge.studio.results;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.QueryExecutionResult.ResultGrid;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.service.DataForgeContext;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Interactive result viewer supporting sorting, filtering, pagination, null visualization,
 * clipboard copy, CSV/JSON/SQL export, and confirmed inline editing when primary keys exist.
 */
public class ResultGridPane extends VBox {

    private final DataForgeContext context;
    private final ResultGrid grid;
    private final ActiveConnectionSession session;
    private final String sourceSchema;
    private final String sourceTable;

    private final TableView<ObservableList<Object>> tableView = new TableView<>();
    private final TextField searchField = new TextField();
    private final ComboBox<Integer> pageSizeBox = new ComboBox<>();
    private final Label pageInfoLabel = new Label();
    private final Button prevBtn = new Button("Prev");
    private final Button nextBtn = new Button("Next");

    private ObservableList<ObservableList<Object>> masterRows;
    private FilteredList<ObservableList<Object>> filteredRows;
    private List<String> primaryKeyColumns = List.of();
    private int currentPage = 0;

    public ResultGridPane(DataForgeContext context,
                          ResultGrid grid,
                          ActiveConnectionSession session,
                          String sourceSchema,
                          String sourceTable) {
        this.context = context;
        this.grid = grid;
        this.session = session;
        this.sourceSchema = sourceSchema;
        this.sourceTable = sourceTable;

        setSpacing(4);
        setPadding(new Insets(4));
        buildToolbar();
        buildTable();
        resolveEditableMetadata();
        loadData();
    }

    private void buildToolbar() {
        HBox bar = new HBox(8);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(2, 4, 2, 4));

        searchField.setPromptText("Search in results...");
        searchField.setPrefWidth(220);
        searchField.textProperty().addListener((obs, o, n) -> {
            currentPage = 0;
            applyFilterAndPage();
        });

        pageSizeBox.getItems().addAll(50, 100, 500, 2000);
        pageSizeBox.setValue(100);
        pageSizeBox.valueProperty().addListener((obs, o, n) -> {
            currentPage = 0;
            applyFilterAndPage();
        });

        prevBtn.setOnAction(e -> {
            if (currentPage > 0) {
                currentPage--;
                applyFilterAndPage();
            }
        });
        nextBtn.setOnAction(e -> {
            int pageSize = pageSizeBox.getValue();
            int total = filteredRows != null ? filteredRows.size() : 0;
            if ((currentPage + 1) * pageSize < total) {
                currentPage++;
                applyFilterAndPage();
            }
        });

        Button exportCsvBtn = new Button("Export CSV");
        exportCsvBtn.setOnAction(e -> exportResults("CSV"));

        Button exportJsonBtn = new Button("Export JSON");
        exportJsonBtn.setOnAction(e -> exportResults("JSON"));

        Button exportSqlBtn = new Button("Export SQL");
        exportSqlBtn.setOnAction(e -> exportResults("SQL"));

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        bar.getChildren().addAll(
                searchField,
                new Label("Page size:"), pageSizeBox,
                prevBtn, pageInfoLabel, nextBtn,
                spacer,
                exportCsvBtn, exportJsonBtn, exportSqlBtn
        );
        getChildren().add(bar);
    }

    private void buildTable() {
        tableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        tableView.getSelectionModel().setCellSelectionEnabled(true);
        tableView.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(tableView, Priority.ALWAYS);

        List<String> names = grid.getColumnNames();
        List<String> types = grid.getColumnTypes();

        for (int i = 0; i < names.size(); i++) {
            final int colIndex = i;
            String colName = names.get(i);
            String colType = i < types.size() ? types.get(i) : "";
            String headerText = colType != null && !colType.isBlank() ? colName + " (" + colType + ")" : colName;

            TableColumn<ObservableList<Object>, Object> col = new TableColumn<>(headerText);
            col.setPrefWidth(Math.max(110, Math.min(260, headerText.length() * 8 + 28)));
            col.setCellValueFactory(param -> {
                ObservableList<Object> row = param.getValue();
                Object val = colIndex < row.size() ? row.get(colIndex) : null;
                return new SimpleObjectProperty<>(val);
            });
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

        // Double-click cell to edit if single-table PK is known
        tableView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && !primaryKeyColumns.isEmpty()) {
                editSelectedCell();
            }
        });

        ContextMenu menu = new ContextMenu();
        MenuItem copyCell = new MenuItem("Copy Cell");
        copyCell.setOnAction(e -> copySelectedCell());
        MenuItem copyRow = new MenuItem("Copy Row (TSV)");
        copyRow.setOnAction(e -> copySelectedRows(false));
        MenuItem copySelected = new MenuItem("Copy Selected Rows (CSV)");
        copySelected.setOnAction(e -> copySelectedRows(true));
        MenuItem editCell = new MenuItem("Edit Cell Value...");
        editCell.setOnAction(e -> editSelectedCell());
        menu.getItems().addAll(copyCell, copyRow, copySelected, editCell);
        tableView.setContextMenu(menu);

        getChildren().add(tableView);
    }

    private void resolveEditableMetadata() {
        if (session == null || sourceTable == null || sourceTable.isBlank()) {
            return;
        }
        try {
            TableMetadata meta = context.getMetadataService().inspectTable(
                    session, session.getActiveDatabase(), sourceSchema, sourceTable);
            List<String> pks = meta.getPrimaryKeyColumns();
            boolean allPksInGrid = !pks.isEmpty() && pks.stream()
                    .allMatch(pk -> grid.getColumnNames().stream().anyMatch(c -> c.equalsIgnoreCase(pk)));
            if (allPksInGrid) {
                this.primaryKeyColumns = pks;
            }
        } catch (Exception ignored) {
        }
    }

    private void loadData() {
        masterRows = FXCollections.observableArrayList();
        for (List<Object> r : grid.getRows()) {
            masterRows.add(FXCollections.observableArrayList(r));
        }
        filteredRows = new FilteredList<>(masterRows, r -> true);
        applyFilterAndPage();
    }

    private void applyFilterAndPage() {
        String filter = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        filteredRows.setPredicate(row -> {
            if (filter.isEmpty()) return true;
            for (Object val : row) {
                if (val != null && String.valueOf(val).toLowerCase().contains(filter)) {
                    return true;
                }
            }
            return false;
        });

        int pageSize = pageSizeBox.getValue() == null ? 100 : pageSizeBox.getValue();
        int total = filteredRows.size();
        int totalPages = Math.max(1, (int) Math.ceil(total / (double) pageSize));
        if (currentPage >= totalPages) {
            currentPage = totalPages - 1;
        }
        int from = currentPage * pageSize;
        int to = Math.min(total, from + pageSize);

        ObservableList<ObservableList<Object>> pageSlice = FXCollections.observableArrayList();
        for (int i = from; i < to; i++) {
            pageSlice.add(filteredRows.get(i));
        }
        SortedList<ObservableList<Object>> sorted = new SortedList<>(pageSlice);
        sorted.comparatorProperty().bind(tableView.comparatorProperty());
        tableView.setItems(sorted);

        pageInfoLabel.setText(String.format("Page %d/%d (%d rows%s)",
                currentPage + 1, totalPages, total, grid.isTruncated() ? "+" : ""));
        prevBtn.setDisable(currentPage <= 0);
        nextBtn.setDisable(to >= total);
    }

    private void editSelectedCell() {
        if (session == null || sourceTable == null || primaryKeyColumns.isEmpty()) {
            showInfo("Inline Edit Unavailable",
                    "Inline editing requires a single-table SELECT containing all primary key columns.");
            return;
        }
        @SuppressWarnings("rawtypes")
        List<TablePosition> selected = new ArrayList<>(tableView.getSelectionModel().getSelectedCells());
        if (selected.isEmpty()) {
            return;
        }
        TablePosition<?, ?> pos = selected.get(0);
        int colIdx = pos.getColumn();
        if (colIdx < 0 || colIdx >= grid.getColumnNames().size()) {
            return;
        }
        String colName = grid.getColumnNames().get(colIdx);
        ObservableList<Object> row = tableView.getItems().get(pos.getRow());
        Object oldVal = colIdx < row.size() ? row.get(colIdx) : null;

        TextInputDialog dialog = new TextInputDialog(oldVal == null ? "" : String.valueOf(oldVal));
        dialog.setTitle("Edit Cell Value");
        dialog.setHeaderText("Update " + sourceTable + "." + colName + " (enter NULL for SQL null)");
        dialog.setContentText("New value:");
        Optional<String> input = dialog.showAndWait();
        if (input.isEmpty()) {
            return;
        }
        String rawNew = input.get();
        Object newVal = "NULL".equals(rawNew) ? null : rawNew;

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Apply UPDATE on " + sourceTable + "." + colName + " = " + (newVal == null ? "NULL" : "'" + newVal + "'") + "?",
                ButtonType.OK, ButtonType.CANCEL);
        confirm.setTitle("Confirm Database Update");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        Map<String, Object> pkValues = new LinkedHashMap<>();
        for (String pkCol : primaryKeyColumns) {
            int pkIdx = findColumnIndex(pkCol);
            pkValues.put(pkCol, pkIdx >= 0 && pkIdx < row.size() ? row.get(pkIdx) : null);
        }

        try {
            context.getQueryExecutionService().updateSingleCell(
                    session, sourceSchema, sourceTable, colName, newVal, pkValues);
            row.set(colIdx, newVal);
            tableView.refresh();
        } catch (Exception ex) {
            Alert err = new Alert(Alert.AlertType.ERROR, "Update failed: " + ex.getMessage(), ButtonType.OK);
            err.showAndWait();
        }
    }

    private int findColumnIndex(String name) {
        for (int i = 0; i < grid.getColumnNames().size(); i++) {
            if (grid.getColumnNames().get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    private void copySelectedCell() {
        @SuppressWarnings("rawtypes")
        List<TablePosition> cells = new ArrayList<>(tableView.getSelectionModel().getSelectedCells());
        if (cells.isEmpty()) return;
        TablePosition<?, ?> pos = cells.get(0);
        Object val = tableView.getItems().get(pos.getRow()).get(pos.getColumn());
        copyToClipboard(val == null ? "" : String.valueOf(val));
    }

    private void copySelectedRows(boolean csv) {
        List<ObservableList<Object>> rows = tableView.getSelectionModel().getSelectedItems();
        if (rows.isEmpty()) return;
        String sep = csv ? "," : "\t";
        StringBuilder sb = new StringBuilder();
        if (csv) {
            sb.append(String.join(",", grid.getColumnNames())).append("\n");
        }
        for (ObservableList<Object> row : rows) {
            String line = row.stream()
                    .map(v -> v == null ? "" : (csv ? "\"" + String.valueOf(v).replace("\"", "\"\"") + "\"" : String.valueOf(v)))
                    .collect(Collectors.joining(sep));
            sb.append(line).append("\n");
        }
        copyToClipboard(sb.toString());
    }

    private void exportResults(String format) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Query Results (" + format + ")");
        String defaultDir = context.getSettings().getDefaultExportLocation();
        if (defaultDir != null && !defaultDir.isBlank()) {
            File dir = new File(defaultDir);
            if (dir.isDirectory()) chooser.setInitialDirectory(dir);
        }
        String ext = switch (format) {
            case "JSON" -> "*.json";
            case "SQL" -> "*.sql";
            default -> "*.csv";
        };
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(format + " Files", ext));
        chooser.setInitialFileName("query_results." + ext.substring(2));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) return;

        try {
            Long connId = session != null && session.getProfile().getId() > 0 ? session.getProfile().getId() : null;
            String src = sourceTable != null ? sourceTable : "query_result";
            long count = switch (format) {
                case "JSON" -> context.getDataExportService().exportGridToJson(grid, file.toPath(), connId, src);
                case "SQL" -> context.getDataExportService().exportGridToSqlInserts(
                        grid, src, session != null ? session.getEngine() : com.dataforge.studio.model.DatabaseEngine.SQLITE,
                        file.toPath(), connId);
                default -> context.getDataExportService().exportGridToCsv(
                        grid, file.toPath(), ',', "", StandardCharsets.UTF_8, connId, src);
            };
            showInfo("Export Complete", "Exported " + count + " row(s) to " + file.getAbsolutePath());
        } catch (Exception ex) {
            Alert err = new Alert(Alert.AlertType.ERROR, "Export failed: " + ex.getMessage(), ButtonType.OK);
            err.showAndWait();
        }
    }

    private void copyToClipboard(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    private void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
