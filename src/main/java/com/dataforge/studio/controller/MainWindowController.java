package com.dataforge.studio.controller;

import com.dataforge.studio.backup.BackupRestorePane;
import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.diagram.ErDiagramPane;
import com.dataforge.studio.editor.SqlEditorTab;
import com.dataforge.studio.importer.ImportWizardDialog;
import com.dataforge.studio.migration.SchemaComparisonPane;
import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.ConnectionGroup;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.DatabaseObjectType;
import com.dataforge.studio.model.ExplainPlanResult;
import com.dataforge.studio.model.IndexMetadata;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.model.QueryHistoryEntry;
import com.dataforge.studio.model.QuerySnippet;
import com.dataforge.studio.model.SavedQuery;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import com.dataforge.studio.security.CredentialMasker;
import com.dataforge.studio.service.DataForgeContext;
import com.dataforge.studio.table.TableDataPane;
import com.dataforge.studio.table.TableDesignerPane;
import com.dataforge.studio.util.SvgIcons;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Primary JavaFX controller orchestrating navigation, connections, database exploration,
 * SQL editor tabs, object inspection, transaction controls, history, and tools.
 */
public class MainWindowController {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    @FXML private HBox logoContainer;
    @FXML private ComboBox<ActiveConnectionSession> activeConnectionCombo;
    @FXML private ToggleButton autoCommitToggle;
    @FXML private Button beginTxnBtn;
    @FXML private Button commitBtn;
    @FXML private Button rollbackBtn;

    @FXML private SplitPane outerVerticalSplit;
    @FXML private SplitPane mainHorizontalSplit;
    @FXML private VBox leftSidebarPane;
    @FXML private TabPane centerTabPane;
    @FXML private VBox rightInspectorPane;
    @FXML private VBox bottomPanelPane;

    @FXML private CheckMenuItem toggleSidebarItem;
    @FXML private CheckMenuItem toggleInspectorItem;
    @FXML private CheckMenuItem toggleBottomItem;

    @FXML private TextField sidebarSearchField;
    @FXML private TreeView<Object> explorerTree;
    @FXML private ListView<SavedQuery> savedQueriesList;
    @FXML private ComboBox<String> snippetCategoryCombo;
    @FXML private ListView<QuerySnippet> snippetsList;

    @FXML private Label inspectorTitleLabel;
    @FXML private TableView<Map.Entry<String, String>> propertiesTable;
    @FXML private TableView<ColumnMetadata> inspectorColumnsTable;
    @FXML private TableView<IndexMetadata> inspectorIndexesTable;

    @FXML private Label qaTypeLabel;
    @FXML private Label qaDurationLabel;
    @FXML private Label qaRowsLabel;
    @FXML private Label qaTablesLabel;
    @FXML private TextArea qaMaskedSqlArea;
    @FXML private TextArea qaExplainPlanArea;

    @FXML private TextArea globalLogArea;
    @FXML private TextField historySearchField;
    @FXML private TableView<QueryHistoryEntry> historyTable;

    @FXML private Circle statusDot;
    @FXML private Label statusConnectionLabel;
    @FXML private Label statusTransactionLabel;
    @FXML private Label statusInfoLabel;

    private DataForgeContext context;

    public void init(DataForgeContext context) {
        this.context = context;

        logoContainer.getChildren().add(0, SvgIcons.icon(SvgIcons.DATABASE, "#3b82f6", 0.9));

        setupActiveConnectionCombo();
        setupExplorerTree();
        setupSavedQueriesAndSnippets();
        setupInspectorTables();
        setupHistoryTable();

        sidebarSearchField.textProperty().addListener((o, a, b) -> refreshExplorerTree());
        historySearchField.textProperty().addListener((o, a, b) -> onRefreshHistory());

        refreshExplorerTree();
        refreshSavedQueries();
        refreshSnippets();
        onRefreshHistory();
        openWelcomeOrInitialTab();
        updateTransactionUi();
    }

    private void setupActiveConnectionCombo() {
        activeConnectionCombo.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getProfile().getName() + " (" + item.getEngine() + ")");
            }
        });
        activeConnectionCombo.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(ActiveConnectionSession item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "Select active connection" : item.getProfile().getName());
            }
        });
        activeConnectionCombo.valueProperty().addListener((o, oldVal, newVal) -> {
            SqlEditorTab activeEditor = getCurrentSqlEditor();
            if (activeEditor != null && newVal != null) {
                activeEditor.setBoundSession(newVal);
            }
            updateTransactionUi();
        });
    }

    private void setupExplorerTree() {
        explorerTree.setShowRoot(false);
        explorerTree.setCellFactory(tv -> new TreeCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setContextMenu(null);
                    return;
                }
                if (item instanceof ConnectionGroup grp) {
                    setText(grp.getName());
                    setGraphic(SvgIcons.icon(SvgIcons.FOLDER, grp.getColorHex(), 0.72));
                    setContextMenu(null);
                } else if (item instanceof ConnectionProfile p) {
                    String fav = p.isFavorite() ? "★ " : "";
                    setText(fav + p.getName() + " [" + p.getEngine().getDisplayName() + "]");
                    String dotColor = switch (p.getStatus()) {
                        case CONNECTED -> "#22c55e";
                        case CONNECTING -> "#f59e0b";
                        case ERROR -> "#ef4444";
                        case DISCONNECTED -> "#6b7280";
                    };
                    setGraphic(new Circle(5, Color.web(dotColor)));
                    setContextMenu(buildConnectionContextMenu(p));
                } else if (item instanceof DatabaseObject obj) {
                    setText(obj.getName());
                    setGraphic(resolveObjectIcon(obj.getType()));
                    setContextMenu(buildObjectContextMenu(obj));
                } else {
                    setText(String.valueOf(item));
                    setGraphic(null);
                    setContextMenu(null);
                }
            }
        });

        explorerTree.getSelectionModel().selectedItemProperty().addListener((obs, oldNode, newNode) -> {
            if (newNode != null && newNode.getValue() instanceof DatabaseObject obj) {
                inspectDatabaseObject(obj);
            }
        });

        explorerTree.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                TreeItem<Object> sel = explorerTree.getSelectionModel().getSelectedItem();
                if (sel == null) return;
                if (sel.getValue() instanceof ConnectionProfile p) {
                    if (p.getStatus() == ConnectionProfile.Status.CONNECTED) {
                        sel.setExpanded(!sel.isExpanded());
                    } else {
                        connectProfile(p, sel);
                    }
                } else if (sel.getValue() instanceof DatabaseObject obj) {
                    if (obj.getType() == DatabaseObjectType.TABLE || obj.getType() == DatabaseObjectType.VIEW) {
                        openTableDataTab(obj);
                    }
                }
            }
        });
    }

    private Node resolveObjectIcon(DatabaseObjectType type) {
        return switch (type) {
            case DATABASE, SCHEMA -> SvgIcons.icon(SvgIcons.DATABASE, "#60a5fa", 0.7);
            case TABLE, CATEGORY_TABLES -> SvgIcons.icon(SvgIcons.TABLE, "#38bdf8", 0.7);
            case VIEW, CATEGORY_VIEWS -> SvgIcons.icon(SvgIcons.VIEW, "#a78bfa", 0.7);
            case INDEX, CATEGORY_INDEXES -> SvgIcons.icon(SvgIcons.KEY, "#fbbf24", 0.7);
            case FUNCTION, PROCEDURE, TRIGGER, SEQUENCE,
                 CATEGORY_FUNCTIONS, CATEGORY_PROCEDURES, CATEGORY_TRIGGERS, CATEGORY_SEQUENCES ->
                    SvgIcons.icon(SvgIcons.CODE, "#4ade80", 0.7);
            default -> SvgIcons.icon(SvgIcons.FOLDER, "#9ca3af", 0.7);
        };
    }

    private ContextMenu buildConnectionContextMenu(ConnectionProfile p) {
        ContextMenu menu = new ContextMenu();
        boolean connected = p.getStatus() == ConnectionProfile.Status.CONNECTED;

        MenuItem connectItem = new MenuItem(connected ? "Reconnect" : "Connect");
        connectItem.setOnAction(e -> {
            TreeItem<Object> item = findTreeItemForConnection(p.getId());
            if (connected) {
                reconnectProfile(p, item);
            } else {
                connectProfile(p, item);
            }
        });

        MenuItem disconnectItem = new MenuItem("Disconnect");
        disconnectItem.setDisable(!connected);
        disconnectItem.setOnAction(e -> disconnectProfile(p));

        MenuItem newSqlItem = new MenuItem("Open SQL Console");
        newSqlItem.setOnAction(e -> {
            if (!connected) {
                connectProfileAndThen(p, session -> openSqlTabWithSession(session, ""));
            } else {
                context.getConnectionManager().getSession(p.getId())
                        .ifPresent(s -> openSqlTabWithSession(s, ""));
            }
        });

        MenuItem editItem = new MenuItem("Edit Connection...");
        editItem.setOnAction(e -> new ConnectionDialog(context, p).showAndWait().ifPresent(saved -> refreshExplorerTree()));

        MenuItem renameItem = new MenuItem("Rename Connection...");
        renameItem.setOnAction(e -> {
            TextInputDialog dlg = new TextInputDialog(p.getName());
            dlg.setTitle("Rename Connection");
            dlg.setHeaderText("Rename '" + p.getName() + "'");
            dlg.showAndWait().ifPresent(newName -> {
                if (!newName.isBlank()) {
                    p.setName(newName.trim());
                    context.getConnectionRepository().save(p);
                    refreshExplorerTree();
                    refreshActiveSessionCombo();
                }
            });
        });

        MenuItem dupItem = new MenuItem("Duplicate Connection");
        dupItem.setOnAction(e -> {
            ConnectionProfile copy = p.copy(p.getName() + " (Copy)");
            context.getConnectionRepository().save(copy);
            refreshExplorerTree();
        });

        MenuItem favItem = new MenuItem(p.isFavorite() ? "Remove from Favorites" : "Mark as Favorite");
        favItem.setOnAction(e -> {
            p.setFavorite(!p.isFavorite());
            context.getConnectionRepository().save(p);
            refreshExplorerTree();
        });

        MenuItem deleteItem = new MenuItem("Delete Connection...");
        deleteItem.setOnAction(e -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Delete connection profile '" + p.getName() + "'?", ButtonType.YES, ButtonType.NO);
            if (confirm.showAndWait().orElse(ButtonType.NO) == ButtonType.YES) {
                context.getConnectionManager().disconnect(p.getId());
                context.getConnectionRepository().delete(p.getId());
                refreshActiveSessionCombo();
                refreshExplorerTree();
            }
        });

        menu.getItems().addAll(connectItem, disconnectItem, newSqlItem,
                new SeparatorMenuItem(), editItem, renameItem, dupItem, favItem,
                new SeparatorMenuItem(), deleteItem);
        return menu;
    }

    private ContextMenu buildObjectContextMenu(DatabaseObject obj) {
        ContextMenu menu = new ContextMenu();
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);

        if (obj.getType() == DatabaseObjectType.TABLE || obj.getType() == DatabaseObjectType.VIEW) {
            MenuItem openData = new MenuItem("View Records (Open Table)");
            openData.setOnAction(e -> openTableDataTab(obj));

            MenuItem viewStruct = new MenuItem("View / Edit Structure...");
            viewStruct.setDisable(obj.getType() == DatabaseObjectType.VIEW);
            viewStruct.setOnAction(e -> openTableDesignerForExisting(obj));

            MenuItem genSql = new MenuItem("Generate CREATE SQL");
            genSql.setOnAction(e -> generateDdlIntoEditor(obj));

            MenuItem exportCsv = new MenuItem("Export Data to CSV...");
            exportCsv.setOnAction(e -> exportTable(obj, "CSV"));

            MenuItem exportJson = new MenuItem("Export Data to JSON...");
            exportJson.setOnAction(e -> exportTable(obj, "JSON"));

            MenuItem renameTable = new MenuItem("Rename Table...");
            renameTable.setDisable(obj.getType() == DatabaseObjectType.VIEW);
            renameTable.setOnAction(e -> renameTablePrompt(obj));

            MenuItem dropTable = new MenuItem("Drop Table...");
            dropTable.setDisable(obj.getType() == DatabaseObjectType.VIEW);
            dropTable.setOnAction(e -> dropTablePrompt(obj));

            menu.getItems().addAll(openData, viewStruct, genSql,
                    new SeparatorMenuItem(), exportCsv, exportJson,
                    new SeparatorMenuItem(), renameTable, dropTable);
        } else if (obj.getType() == DatabaseObjectType.CATEGORY_TABLES || obj.getType() == DatabaseObjectType.SCHEMA) {
            MenuItem createTable = new MenuItem("Create New Table...");
            createTable.setOnAction(e -> {
                if (session != null) {
                    Tab tab = new Tab("New Table", new TableDesignerPane(context, session, null, this::refreshExplorerTree));
                    centerTabPane.getTabs().add(tab);
                    centerTabPane.getSelectionModel().select(tab);
                }
            });
            MenuItem erDiagram = new MenuItem("Open ER Diagram");
            erDiagram.setOnAction(e -> {
                if (session != null) {
                    Tab tab = new Tab("ER Diagram: " + session.getProfile().getName(),
                            new ErDiagramPane(context, session, obj.getSchema()));
                    centerTabPane.getTabs().add(tab);
                    centerTabPane.getSelectionModel().select(tab);
                }
            });
            menu.getItems().addAll(createTable, erDiagram);
        }

        MenuItem refresh = new MenuItem("Refresh");
        refresh.setOnAction(e -> {
            if (session != null) {
                TreeItem<Object> connItem = findTreeItemForConnection(obj.getConnectionId());
                if (connItem != null) populateConnectionChildren(session, connItem);
            }
        });
        menu.getItems().add(refresh);
        return menu;
    }

    private void setupSavedQueriesAndSnippets() {
        savedQueriesList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                SavedQuery sq = savedQueriesList.getSelectionModel().getSelectedItem();
                if (sq != null) {
                    ActiveConnectionSession s = sq.getConnectionId() != null
                            ? context.getConnectionManager().getSession(sq.getConnectionId()).orElse(getSelectedSession())
                            : getSelectedSession();
                    SqlEditorTab editor = openSqlTabWithSession(s, sq.getSqlText());
                    editor.setSavedQuery(sq);
                }
            }
        });

        ContextMenu sqCtx = new ContextMenu();
        MenuItem delSq = new MenuItem("Delete Saved Query");
        delSq.setOnAction(e -> {
            SavedQuery sq = savedQueriesList.getSelectionModel().getSelectedItem();
            if (sq != null) {
                context.getSavedQueryRepository().delete(sq.getId());
                refreshSavedQueries();
            }
        });
        sqCtx.getItems().add(delSq);
        savedQueriesList.setContextMenu(sqCtx);

        snippetCategoryCombo.valueProperty().addListener((o, a, b) -> filterSnippets());
        snippetsList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                QuerySnippet sn = snippetsList.getSelectionModel().getSelectedItem();
                if (sn != null) {
                    SqlEditorTab editor = getCurrentSqlEditor();
                    if (editor == null) {
                        editor = openSqlTabWithSession(getSelectedSession(), "");
                    }
                    editor.insertTextAtCaret(sn.getSqlTemplate());
                }
            }
        });
        ContextMenu snCtx = new ContextMenu();
        MenuItem delSn = new MenuItem("Delete Custom Snippet");
        delSn.setOnAction(e -> {
            QuerySnippet sn = snippetsList.getSelectionModel().getSelectedItem();
            if (sn != null && !sn.isBuiltIn()) {
                context.getSnippetRepository().delete(sn.getId());
                refreshSnippets();
            }
        });
        snCtx.getItems().add(delSn);
        snippetsList.setContextMenu(snCtx);
    }

    private void setupInspectorTables() {
        TableColumn<Map.Entry<String, String>, String> propKey = new TableColumn<>("Property");
        propKey.setPrefWidth(110);
        propKey.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getKey()));
        TableColumn<Map.Entry<String, String>, String> propVal = new TableColumn<>("Value");
        propVal.setPrefWidth(160);
        propVal.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getValue()));
        propertiesTable.getColumns().addAll(propKey, propVal);

        TableColumn<ColumnMetadata, String> colName = new TableColumn<>("Column");
        colName.setPrefWidth(110);
        colName.setCellValueFactory(p -> new SimpleStringProperty(
                (p.getValue().isPrimaryKey() ? "PK " : "") + p.getValue().getName()));
        TableColumn<ColumnMetadata, String> colType = new TableColumn<>("Type");
        colType.setPrefWidth(100);
        colType.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getFormattedType()));
        TableColumn<ColumnMetadata, String> colNull = new TableColumn<>("Null");
        colNull.setPrefWidth(55);
        colNull.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().isNullable() ? "YES" : "NO"));
        inspectorColumnsTable.getColumns().addAll(colName, colType, colNull);

        TableColumn<IndexMetadata, String> idxName = new TableColumn<>("Index");
        idxName.setPrefWidth(120);
        idxName.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getName()));
        TableColumn<IndexMetadata, String> idxCols = new TableColumn<>("Columns");
        idxCols.setPrefWidth(130);
        idxCols.setCellValueFactory(p -> new SimpleStringProperty(String.join(", ", p.getValue().getColumns())));
        inspectorIndexesTable.getColumns().addAll(idxName, idxCols);
    }

    private void setupHistoryTable() {
        TableColumn<QueryHistoryEntry, String> timeCol = new TableColumn<>("Time");
        timeCol.setPrefWidth(145);
        timeCol.setCellValueFactory(p -> new SimpleStringProperty(
                p.getValue().getExecutedAt() != null ? TIME_FMT.format(p.getValue().getExecutedAt()) : ""));

        TableColumn<QueryHistoryEntry, String> connCol = new TableColumn<>("Connection");
        connCol.setPrefWidth(140);
        connCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getConnectionName()));

        TableColumn<QueryHistoryEntry, String> statusCol = new TableColumn<>("Status");
        statusCol.setPrefWidth(75);
        statusCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().isSuccess() ? "OK" : "ERROR"));

        TableColumn<QueryHistoryEntry, String> durCol = new TableColumn<>("Duration");
        durCol.setPrefWidth(80);
        durCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getDurationMs() + " ms"));

        TableColumn<QueryHistoryEntry, String> favCol = new TableColumn<>("Fav");
        favCol.setPrefWidth(45);
        favCol.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().isFavorite() ? "★" : ""));

        TableColumn<QueryHistoryEntry, String> sqlCol = new TableColumn<>("SQL");
        sqlCol.setPrefWidth(520);
        sqlCol.setCellValueFactory(p -> new SimpleStringProperty(
                p.getValue().getSqlText().replaceAll("\\s+", " ").trim()));

        historyTable.getColumns().addAll(timeCol, connCol, statusCol, durCol, favCol, sqlCol);
        historyTable.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                onRerunHistory();
            }
        });
    }

    public void refreshExplorerTree() {
        String filter = sidebarSearchField.getText() == null ? "" : sidebarSearchField.getText().trim().toLowerCase();
        List<ConnectionGroup> groups = context.getConnectionRepository().findAllGroups();
        List<ConnectionProfile> profiles = context.getConnectionRepository().findAllConnections();

        TreeItem<Object> root = new TreeItem<>("Root");
        for (ConnectionGroup g : groups) {
            TreeItem<Object> groupItem = new TreeItem<>(g);
            groupItem.setExpanded(true);
            for (ConnectionProfile p : profiles) {
                if (p.getGroupId() != null && p.getGroupId() == g.getId()) {
                    if (filter.isEmpty() || p.getName().toLowerCase().contains(filter)
                            || p.getEngine().getDisplayName().toLowerCase().contains(filter)) {
                        TreeItem<Object> connItem = createConnectionTreeItem(p);
                        groupItem.getChildren().add(connItem);
                    }
                }
            }
            if (!groupItem.getChildren().isEmpty() || filter.isEmpty()) {
                root.getChildren().add(groupItem);
            }
        }

        // Ungrouped connections
        for (ConnectionProfile p : profiles) {
            if (p.getGroupId() == null) {
                if (filter.isEmpty() || p.getName().toLowerCase().contains(filter)) {
                    root.getChildren().add(createConnectionTreeItem(p));
                }
            }
        }
        explorerTree.setRoot(root);
    }

    private TreeItem<Object> createConnectionTreeItem(ConnectionProfile p) {
        Optional<ActiveConnectionSession> active = context.getConnectionManager().getSession(p.getId());
        if (active.isPresent()) {
            p.setStatus(ConnectionProfile.Status.CONNECTED);
        }
        TreeItem<Object> item = new TreeItem<>(p);
        if (active.isPresent()) {
            populateConnectionChildren(active.get(), item);
            item.setExpanded(true);
        }
        return item;
    }

    private void connectProfile(ConnectionProfile p, TreeItem<Object> treeItem) {
        connectProfileAndThen(p, session -> {
            if (treeItem != null) {
                populateConnectionChildren(session, treeItem);
                treeItem.setExpanded(true);
            }
        });
    }

    private void connectProfileAndThen(ConnectionProfile p, java.util.function.Consumer<ActiveConnectionSession> onSuccess) {
        p.setStatus(ConnectionProfile.Status.CONNECTING);
        explorerTree.refresh();
        appendGlobalLog("Connecting to '" + p.getName() + "' (" + p.getEngine().getDisplayName() + ")...");

        context.getBackgroundExecutor().submit(() -> {
            try {
                ActiveConnectionSession session = context.getConnectionManager().connect(p);
                Platform.runLater(() -> {
                    refreshActiveSessionCombo();
                    activeConnectionCombo.setValue(session);
                    explorerTree.refresh();
                    updateTransactionUi();
                    appendGlobalLog("Connected to '" + p.getName() + "' — "
                            + session.getServerProductName() + " " + session.getServerProductVersion());
                    if (onSuccess != null) onSuccess.accept(session);
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    p.setStatus(ConnectionProfile.Status.ERROR);
                    explorerTree.refresh();
                    appendGlobalLog("Connection error for '" + p.getName() + "': "
                            + CredentialMasker.maskJdbcUrl(ex.getMessage()));
                    new Alert(Alert.AlertType.ERROR,
                            "Failed to connect to '" + p.getName() + "':\n" + ex.getMessage(),
                            ButtonType.OK).showAndWait();
                });
            }
        });
    }

    private void reconnectProfile(ConnectionProfile p, TreeItem<Object> item) {
        disconnectProfile(p);
        connectProfile(p, item);
    }

    private void disconnectProfile(ConnectionProfile p) {
        Optional<ActiveConnectionSession> active = context.getConnectionManager().getSession(p.getId());
        if (active.isPresent() && active.get().hasPendingChanges()) {
            Alert warn = new Alert(Alert.AlertType.CONFIRMATION,
                    "Connection '" + p.getName() + "' has uncommitted transaction changes.\n"
                            + "Disconnecting will ROLLBACK pending changes. Continue?",
                    ButtonType.YES, ButtonType.NO);
            warn.setTitle("Uncommitted Transaction Changes");
            if (warn.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                return;
            }
        }
        context.getConnectionManager().disconnect(p.getId());
        TreeItem<Object> item = findTreeItemForConnection(p.getId());
        if (item != null) {
            item.getChildren().clear();
        }
        refreshActiveSessionCombo();
        explorerTree.refresh();
        updateTransactionUi();
        appendGlobalLog("Disconnected '" + p.getName() + "'.");
    }

    private void populateConnectionChildren(ActiveConnectionSession session, TreeItem<Object> connItem) {
        context.getBackgroundExecutor().submit(() -> {
            try {
                List<String> databases = context.getMetadataService().getDatabases(session);
                List<TreeItem<Object>> dbNodes = new ArrayList<>();
                for (String db : databases) {
                    DatabaseObject dbObj = new DatabaseObject(
                            session.getProfile().getId(), db, "", db, DatabaseObjectType.DATABASE);
                    TreeItem<Object> dbNode = new TreeItem<>(dbObj);

                    List<String> schemas = context.getMetadataService().getSchemas(session, db);
                    for (String schema : schemas) {
                        DatabaseObject schemaObj = new DatabaseObject(
                                session.getProfile().getId(), db, schema, schema, DatabaseObjectType.SCHEMA);
                        TreeItem<Object> schemaNode = new TreeItem<>(schemaObj);

                        TreeItem<Object> tablesCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Tables", DatabaseObjectType.CATEGORY_TABLES));
                        for (DatabaseObject t : context.getMetadataService().getTables(session, db, schema)) {
                            tablesCat.getChildren().add(new TreeItem<>(t));
                        }

                        TreeItem<Object> viewsCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Views", DatabaseObjectType.CATEGORY_VIEWS));
                        for (DatabaseObject v : context.getMetadataService().getViews(session, db, schema)) {
                            viewsCat.getChildren().add(new TreeItem<>(v));
                        }

                        TreeItem<Object> idxCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Indexes", DatabaseObjectType.CATEGORY_INDEXES));
                        for (DatabaseObject idx : context.getMetadataService().getIndexes(session, db, schema)) {
                            idxCat.getChildren().add(new TreeItem<>(idx));
                        }

                        TreeItem<Object> fnCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Functions", DatabaseObjectType.CATEGORY_FUNCTIONS));
                        for (DatabaseObject fn : context.getMetadataService().getFunctions(session, db, schema)) {
                            fnCat.getChildren().add(new TreeItem<>(fn));
                        }

                        TreeItem<Object> procCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Procedures", DatabaseObjectType.CATEGORY_PROCEDURES));
                        for (DatabaseObject pr : context.getMetadataService().getProcedures(session, db, schema)) {
                            procCat.getChildren().add(new TreeItem<>(pr));
                        }

                        TreeItem<Object> trigCat = new TreeItem<>(new DatabaseObject(
                                session.getProfile().getId(), db, schema, "Triggers", DatabaseObjectType.CATEGORY_TRIGGERS));
                        for (DatabaseObject tr : context.getMetadataService().getTriggers(session, db, schema)) {
                            trigCat.getChildren().add(new TreeItem<>(tr));
                        }

                        schemaNode.getChildren().addAll(tablesCat, viewsCat, idxCat, fnCat, procCat, trigCat);

                        if (session.getEngine().isSupportsSequences()) {
                            TreeItem<Object> seqCat = new TreeItem<>(new DatabaseObject(
                                    session.getProfile().getId(), db, schema, "Sequences", DatabaseObjectType.CATEGORY_SEQUENCES));
                            for (DatabaseObject sq : context.getMetadataService().getSequences(session, db, schema)) {
                                seqCat.getChildren().add(new TreeItem<>(sq));
                            }
                            schemaNode.getChildren().add(seqCat);
                        }

                        tablesCat.setExpanded(true);
                        schemaNode.setExpanded(true);
                        dbNode.getChildren().add(schemaNode);
                    }
                    dbNode.setExpanded(true);
                    dbNodes.add(dbNode);
                }
                Platform.runLater(() -> connItem.getChildren().setAll(dbNodes));
            } catch (Exception ex) {
                Platform.runLater(() -> appendGlobalLog("Metadata inspection error: " + ex.getMessage()));
            }
        });
    }

    private void inspectDatabaseObject(DatabaseObject obj) {
        inspectorTitleLabel.setText(obj.getType().name() + ": " + obj.getName());
        propertiesTable.setItems(FXCollections.observableArrayList(obj.getProperties().entrySet()));
        inspectorColumnsTable.getItems().clear();
        inspectorIndexesTable.getItems().clear();

        if (obj.getType() != DatabaseObjectType.TABLE && obj.getType() != DatabaseObjectType.VIEW) {
            return;
        }
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;

        context.getBackgroundExecutor().submit(() -> {
            try {
                TableMetadata meta = context.getMetadataService().inspectTable(
                        session, obj.getCatalog(), obj.getSchema(), obj.getName());
                Platform.runLater(() -> {
                    inspectorColumnsTable.setItems(FXCollections.observableArrayList(meta.getColumns()));
                    inspectorIndexesTable.setItems(FXCollections.observableArrayList(meta.getIndexes()));
                });
            } catch (Exception ignored) {
            }
        });
    }

    private void openTableDataTab(DatabaseObject obj) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        TableDataPane pane = new TableDataPane(context, session, obj.getSchema(), obj.getName());
        Tab tab = new Tab(obj.getName() + " [Data]", pane);
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
    }

    private void openTableDesignerForExisting(DatabaseObject obj) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        try {
            TableMetadata meta = context.getMetadataService().inspectTable(
                    session, obj.getCatalog(), obj.getSchema(), obj.getName());
            Tab tab = new Tab(obj.getName() + " [Structure]",
                    new TableDesignerPane(context, session, meta, this::refreshExplorerTree));
            centerTabPane.getTabs().add(tab);
            centerTabPane.getSelectionModel().select(tab);
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to inspect table: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void generateDdlIntoEditor(DatabaseObject obj) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        try {
            String ddl = context.getMetadataService().generateTableDdl(
                    session, obj.getCatalog(), obj.getSchema(), obj.getName());
            openSqlTabWithSession(session, ddl);
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to generate SQL: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void renameTablePrompt(DatabaseObject obj) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        TextInputDialog dlg = new TextInputDialog(obj.getName());
        dlg.setTitle("Rename Table");
        dlg.setHeaderText("Rename table '" + obj.getName() + "'");
        dlg.showAndWait().ifPresent(newName -> {
            if (!newName.isBlank() && !newName.equals(obj.getName())) {
                String sql = session.getDialect().generateRenameTableSql(obj.getSchema(), obj.getName(), newName.trim());
                QueryExecutionResult res = context.getQueryExecutionService().executeSql(session, sql, 30, 100);
                if (res.isSuccess()) {
                    onRefreshExplorer();
                } else {
                    new Alert(Alert.AlertType.ERROR, "Rename failed: " + res.getErrorMessage(), ButtonType.OK).showAndWait();
                }
            }
        });
    }

    private void dropTablePrompt(DatabaseObject obj) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Permanently DROP table '" + obj.getName() + "'? This cannot be undone.",
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm Drop Table");
        if (confirm.showAndWait().orElse(ButtonType.NO) == ButtonType.YES) {
            String sql = session.getDialect().generateDropTableSql(obj.getSchema(), obj.getName());
            QueryExecutionResult res = context.getQueryExecutionService().executeSql(session, sql, 30, 100);
            if (res.isSuccess()) {
                onRefreshExplorer();
            } else {
                new Alert(Alert.AlertType.ERROR, "Drop failed: " + res.getErrorMessage(), ButtonType.OK).showAndWait();
            }
        }
    }

    private void exportTable(DatabaseObject obj, String format) {
        ActiveConnectionSession session = context.getConnectionManager().getSession(obj.getConnectionId()).orElse(null);
        if (session == null) return;
        FileChooser fc = new FileChooser();
        fc.setTitle("Export " + obj.getName() + " to " + format);
        fc.setInitialFileName(obj.getName() + ("JSON".equals(format) ? ".json" : ".csv"));
        File file = fc.showSaveDialog(centerTabPane.getScene().getWindow());
        if (file == null) return;

        context.getBackgroundExecutor().submit(() -> {
            try {
                long rows = "JSON".equals(format)
                        ? context.getDataExportService().streamTableToJson(session, obj.getSchema(), obj.getName(), file.toPath())
                        : context.getDataExportService().streamTableToCsv(session, obj.getSchema(), obj.getName(), file.toPath(), ',', "");
                Platform.runLater(() -> new Alert(Alert.AlertType.INFORMATION,
                        "Exported " + rows + " row(s) to " + file.getAbsolutePath(), ButtonType.OK).showAndWait());
            } catch (Exception ex) {
                Platform.runLater(() -> new Alert(Alert.AlertType.ERROR,
                        "Export failed: " + ex.getMessage(), ButtonType.OK).showAndWait());
            }
        });
    }

    private void openWelcomeOrInitialTab() {
        VBox welcome = new VBox(12);
        welcome.setAlignment(Pos.CENTER);
        welcome.setPadding(new Insets(30));

        Label title = new Label("DataForge Studio");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #f1f5f9;");
        Label sub = new Label("Local Database Management & SQL Development Environment");
        sub.setStyle("-fx-text-fill: #94a3b8; -fx-font-size: 13px;");

        Button newConnBtn = new Button("Create Database Connection");
        newConnBtn.getStyleClass().add("primary-btn");
        newConnBtn.setOnAction(e -> onNewConnection());

        Button newSqlBtn = new Button("Open SQL Editor Tab (Ctrl+N)");
        newSqlBtn.setOnAction(e -> onNewSqlTab());

        HBox btns = new HBox(12, newConnBtn, newSqlBtn);
        btns.setAlignment(Pos.CENTER);
        welcome.getChildren().addAll(SvgIcons.icon(SvgIcons.DATABASE, "#3b82f6", 1.8), title, sub, btns);

        Tab welcomeTab = new Tab("Welcome", welcome);
        centerTabPane.getTabs().add(welcomeTab);
    }

    public SqlEditorTab openSqlTabWithSession(ActiveConnectionSession session, String initialSql) {
        int num = centerTabPane.getTabs().size() + 1;
        Tab tab = new Tab("SQL-" + num);
        SqlEditorTab editor = new SqlEditorTab(context, tab, session);
        if (initialSql != null && !initialSql.isEmpty()) {
            editor.setSqlText(initialSql);
        }
        editor.setOnExecutionCompleted(res -> {
            updateQueryAnalysisMetrics(res);
            onRefreshHistory();
            updateTransactionUi();
            appendGlobalLog((res.isSuccess() ? "OK: " : "ERR: ")
                    + res.getQueryType() + " (" + res.getDurationMs() + " ms) "
                    + (res.isSuccess() ? "" : res.getErrorMessage()));
        });
        editor.setOnExplainCompleted(this::updateExplainAnalysis);

        tab.setContent(editor);
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
        return editor;
    }

    private void updateQueryAnalysisMetrics(QueryExecutionResult res) {
        qaTypeLabel.setText(res.getQueryType());
        qaDurationLabel.setText(res.getDurationMs() + " ms (measured)");
        long rows = res.getResultGrids().isEmpty()
                ? res.getTotalRowsAffected()
                : res.getResultGrids().get(0).getRows().size();
        qaRowsLabel.setText(String.valueOf(rows));
        SqlAnalysisService.SqlInspection insp = context.getSqlAnalysisService().inspect(res.getSqlText());
        qaTablesLabel.setText(insp.referencedTables().isEmpty() ? "-" : String.join(", ", insp.referencedTables()));
        qaMaskedSqlArea.setText(CredentialMasker.maskSqlCredentials(res.getSqlText()));
    }

    private void updateExplainAnalysis(ExplainPlanResult plan) {
        qaTypeLabel.setText(plan.getQueryType());
        qaDurationLabel.setText(plan.getExplainDurationMs() + " ms (EXPLAIN)");
        qaTablesLabel.setText(plan.getReferencedTables().isEmpty() ? "-" : String.join(", ", plan.getReferencedTables()));
        qaMaskedSqlArea.setText(plan.getMaskedParametersSummary());
        qaExplainPlanArea.setText(plan.isSupported() ? plan.getRawPlanText() : plan.getWarningMessage());
    }

    private void refreshActiveSessionCombo() {
        ActiveConnectionSession current = activeConnectionCombo.getValue();
        activeConnectionCombo.setItems(FXCollections.observableArrayList(
                context.getConnectionManager().getActiveSessions()));
        if (current != null && current.isConnected()) {
            activeConnectionCombo.setValue(current);
        } else if (!activeConnectionCombo.getItems().isEmpty()) {
            activeConnectionCombo.getSelectionModel().selectFirst();
        }
    }

    private void updateTransactionUi() {
        ActiveConnectionSession session = getSelectedSession();
        if (session == null || !session.isConnected()) {
            statusDot.getStyleClass().setAll("status-dot-disconnected");
            statusConnectionLabel.setText("Disconnected");
            statusTransactionLabel.setText("No Active Session");
            autoCommitToggle.setDisable(true);
            beginTxnBtn.setDisable(true);
            commitBtn.setDisable(true);
            rollbackBtn.setDisable(true);
            return;
        }
        statusConnectionLabel.setText("Connected: " + session.getProfile().getName()
                + " (" + session.getEngine().getDisplayName() + ")");
        autoCommitToggle.setDisable(false);
        autoCommitToggle.setSelected(session.isAutoCommit());

        if (session.isInTransaction()) {
            statusDot.getStyleClass().setAll("status-dot-txn");
            statusTransactionLabel.setText(session.hasPendingChanges()
                    ? "IN TRANSACTION • Pending Changes"
                    : "IN TRANSACTION (Manual Commit)");
            beginTxnBtn.setDisable(true);
            commitBtn.setDisable(false);
            rollbackBtn.setDisable(false);
        } else {
            statusDot.getStyleClass().setAll("status-dot-connected");
            statusTransactionLabel.setText("Auto-Commit");
            beginTxnBtn.setDisable(false);
            commitBtn.setDisable(true);
            rollbackBtn.setDisable(true);
        }
    }

    private ActiveConnectionSession getSelectedSession() {
        SqlEditorTab editor = getCurrentSqlEditor();
        if (editor != null && editor.getBoundSession() != null && editor.getBoundSession().isConnected()) {
            return editor.getBoundSession();
        }
        return activeConnectionCombo.getValue();
    }

    private SqlEditorTab getCurrentSqlEditor() {
        Tab t = centerTabPane.getSelectionModel().getSelectedItem();
        if (t != null && t.getContent() instanceof SqlEditorTab ed) {
            return ed;
        }
        return null;
    }

    private TreeItem<Object> findTreeItemForConnection(long connectionId) {
        if (explorerTree.getRoot() == null) return null;
        return findConnItemRecursive(explorerTree.getRoot(), connectionId);
    }

    private TreeItem<Object> findConnItemRecursive(TreeItem<Object> node, long id) {
        if (node.getValue() instanceof ConnectionProfile p && p.getId() == id) {
            return node;
        }
        for (TreeItem<Object> child : node.getChildren()) {
            TreeItem<Object> found = findConnItemRecursive(child, id);
            if (found != null) return found;
        }
        return null;
    }

    private void refreshSavedQueries() {
        savedQueriesList.setItems(FXCollections.observableArrayList(context.getSavedQueryRepository().findAll()));
    }

    private void refreshSnippets() {
        List<QuerySnippet> all = context.getSnippetRepository().findAll();
        List<String> cats = new ArrayList<>();
        cats.add("All");
        all.stream().map(QuerySnippet::getCategory).distinct().sorted().forEach(cats::add);
        String prev = snippetCategoryCombo.getValue();
        snippetCategoryCombo.setItems(FXCollections.observableArrayList(cats));
        snippetCategoryCombo.setValue(prev != null && cats.contains(prev) ? prev : "All");
        filterSnippets();
    }

    private void filterSnippets() {
        String cat = snippetCategoryCombo.getValue();
        List<QuerySnippet> all = context.getSnippetRepository().findAll();
        if (cat == null || "All".equals(cat)) {
            snippetsList.setItems(FXCollections.observableArrayList(all));
        } else {
            snippetsList.setItems(FXCollections.observableArrayList(
                    all.stream().filter(s -> cat.equals(s.getCategory())).toList()));
        }
    }

    private void appendGlobalLog(String line) {
        globalLogArea.appendText("[" + TIME_FMT.format(java.time.Instant.now()) + "] " + line + "\n");
    }

    public boolean confirmCloseWithPendingTransactions() {
        for (ActiveConnectionSession s : context.getConnectionManager().getActiveSessions()) {
            if (s.hasPendingChanges()) {
                Alert warn = new Alert(Alert.AlertType.CONFIRMATION,
                        "Connection '" + s.getProfile().getName() + "' has uncommitted transaction changes.\n"
                                + "Exit anyway (changes will be rolled back)?",
                        ButtonType.YES, ButtonType.NO);
                warn.setTitle("Uncommitted Changes");
                if (warn.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                    return false;
                }
            }
        }
        return true;
    }

    // --- FXML Action Handlers ---

    @FXML public void onNewConnection() {
        new ConnectionDialog(context, null).showAndWait().ifPresent(saved -> refreshExplorerTree());
    }

    @FXML public void onNewConnectionGroup() {
        TextInputDialog dlg = new TextInputDialog();
        dlg.setTitle("New Connection Group");
        dlg.setHeaderText("Create a new connection group");
        dlg.setContentText("Group name:");
        dlg.showAndWait().ifPresent(name -> {
            if (!name.isBlank()) {
                context.getConnectionRepository().saveGroup(name.trim(), "#3B82F6");
                refreshExplorerTree();
            }
        });
    }

    @FXML public void onNewSqlTab() {
        openSqlTabWithSession(getSelectedSession(), "");
    }

    @FXML public void onOpenSqlFile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Open SQL File");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQL Files", "*.sql", "*.*"));
        File f = fc.showOpenDialog(centerTabPane.getScene().getWindow());
        if (f != null) {
            try {
                String sql = Files.readString(f.toPath(), StandardCharsets.UTF_8);
                SqlEditorTab ed = openSqlTabWithSession(getSelectedSession(), sql);
                centerTabPane.getSelectionModel().getSelectedItem().setText(f.getName());
            } catch (Exception ex) {
                new Alert(Alert.AlertType.ERROR, "Could not read file: " + ex.getMessage(), ButtonType.OK).showAndWait();
            }
        }
    }

    @FXML public void onSaveSqlFile() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.saveToFile();
    }

    @FXML public void onSaveQueryToLibrary() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) {
            ed.saveToMetadata();
            refreshSavedQueries();
        }
    }

    @FXML public void onExecuteQuery() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.executeQueryOrSelection(false);
    }

    @FXML public void onExecuteScript() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.executeQueryOrSelection(true);
    }

    @FXML public void onCancelQuery() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.cancelRunningQuery();
    }

    @FXML public void onExplainQuery() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.runExplain();
    }

    @FXML public void onFormatSql() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.formatSql();
    }

    @FXML public void onToggleComment() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.toggleLineComments();
    }

    @FXML public void onFind() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.showFindReplace(false);
    }

    @FXML public void onReplace() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.showFindReplace(true);
    }

    @FXML public void onTriggerAutocomplete() {
        SqlEditorTab ed = getCurrentSqlEditor();
        if (ed != null) ed.triggerAutocomplete();
    }

    @FXML public void onToggleAutoCommit() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) return;
        try {
            s.setAutoCommit(autoCommitToggle.isSelected());
            updateTransactionUi();
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to change auto-commit: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML public void onBeginTransaction() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) return;
        try {
            s.beginTransaction();
            updateTransactionUi();
            appendGlobalLog("Transaction started on '" + s.getProfile().getName() + "'.");
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Begin transaction failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML public void onCommitTransaction() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) return;
        try {
            s.commit();
            updateTransactionUi();
            appendGlobalLog("Transaction committed on '" + s.getProfile().getName() + "'.");
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Commit failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML public void onRollbackTransaction() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) return;
        try {
            s.rollback();
            updateTransactionUi();
            appendGlobalLog("Transaction rolled back on '" + s.getProfile().getName() + "'.");
        } catch (SQLException ex) {
            new Alert(Alert.AlertType.ERROR, "Rollback failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    @FXML public void onOpenNewTableDesigner() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) {
            new Alert(Alert.AlertType.WARNING, "Connect to a database first.", ButtonType.OK).showAndWait();
            return;
        }
        Tab tab = new Tab("Create Table", new TableDesignerPane(context, s, null, this::refreshExplorerTree));
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
    }

    @FXML public void onOpenErDiagram() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) {
            new Alert(Alert.AlertType.WARNING, "Connect to a database first.", ButtonType.OK).showAndWait();
            return;
        }
        Tab tab = new Tab("ER Diagram: " + s.getProfile().getName(),
                new ErDiagramPane(context, s, s.getActiveSchema()));
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
    }

    @FXML public void onOpenSchemaComparison() {
        Tab tab = new Tab("Schema Comparison", new SchemaComparisonPane(context));
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
    }

    @FXML public void onOpenBackupRestore() {
        Tab tab = new Tab("Backup & Restore", new BackupRestorePane(context));
        centerTabPane.getTabs().add(tab);
        centerTabPane.getSelectionModel().select(tab);
    }

    @FXML public void onOpenImportWizard() {
        ActiveConnectionSession s = getSelectedSession();
        if (s == null) {
            new Alert(Alert.AlertType.WARNING, "Connect to a database before importing data.", ButtonType.OK).showAndWait();
            return;
        }
        new ImportWizardDialog(context, s, null, this::refreshExplorerTree).showAndWait();
    }

    @FXML public void onExportProfiles() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Export Connection Profiles (Without Credentials)");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files", "*.json"));
        fc.setInitialFileName("dataforge-connections.json");
        File f = fc.showSaveDialog(centerTabPane.getScene().getWindow());
        if (f != null) {
            try {
                List<ConnectionProfile> all = context.getConnectionRepository().findAllConnections();
                context.getConnectionManager().exportProfilesWithoutCredentials(all, f.toPath());
                new Alert(Alert.AlertType.INFORMATION,
                        "Exported " + all.size() + " profile(s) without credentials.", ButtonType.OK).showAndWait();
            } catch (Exception ex) {
                new Alert(Alert.AlertType.ERROR, "Export failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
            }
        }
    }

    @FXML public void onImportProfiles() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Import Connection Profiles");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files", "*.json"));
        File f = fc.showOpenDialog(centerTabPane.getScene().getWindow());
        if (f != null) {
            try {
                List<ConnectionProfile> imported = context.getConnectionManager().importProfiles(f.toPath());
                refreshExplorerTree();
                new Alert(Alert.AlertType.INFORMATION,
                        "Imported " + imported.size() + " connection profile(s). Re-enter passwords if needed.",
                        ButtonType.OK).showAndWait();
            } catch (Exception ex) {
                new Alert(Alert.AlertType.ERROR, "Import failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
            }
        }
    }

    @FXML public void onCreateSnippet() {
        Dialog<QuerySnippet> dlg = new Dialog<>();
        dlg.setTitle("Create SQL Snippet");
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField nameF = new TextField();
        TextField catF = new TextField("Custom");
        TextArea sqlA = new TextArea();
        sqlA.setPrefRowCount(5);

        GridPane gp = new GridPane();
        gp.setHgap(8);
        gp.setVgap(8);
        gp.setPadding(new Insets(10));
        gp.add(new Label("Name:"), 0, 0); gp.add(nameF, 1, 0);
        gp.add(new Label("Category:"), 0, 1); gp.add(catF, 1, 1);
        gp.add(new Label("SQL Template:"), 0, 2); gp.add(sqlA, 1, 2);
        dlg.getDialogPane().setContent(gp);

        dlg.setResultConverter(btn -> {
            if (btn != ButtonType.OK || nameF.getText().isBlank()) return null;
            QuerySnippet sn = new QuerySnippet();
            sn.setName(nameF.getText().trim());
            sn.setCategory(catF.getText().isBlank() ? "Custom" : catF.getText().trim());
            sn.setSqlTemplate(sqlA.getText());
            return context.getSnippetRepository().save(sn);
        });
        dlg.showAndWait().ifPresent(s -> refreshSnippets());
    }

    @FXML public void onRefreshExplorer() {
        refreshExplorerTree();
        for (ActiveConnectionSession s : context.getConnectionManager().getActiveSessions()) {
            TreeItem<Object> item = findTreeItemForConnection(s.getProfile().getId());
            if (item != null) populateConnectionChildren(s, item);
        }
    }

    @FXML public void onTogglePanels() {
        leftSidebarPane.setVisible(toggleSidebarItem.isSelected());
        leftSidebarPane.setManaged(toggleSidebarItem.isSelected());
        rightInspectorPane.setVisible(toggleInspectorItem.isSelected());
        rightInspectorPane.setManaged(toggleInspectorItem.isSelected());
        bottomPanelPane.setVisible(toggleBottomItem.isSelected());
        bottomPanelPane.setManaged(toggleBottomItem.isSelected());
    }

    @FXML public void onRefreshHistory() {
        historyTable.setItems(FXCollections.observableArrayList(
                context.getQueryHistoryRepository().search(historySearchField.getText(), 300)));
    }

    @FXML public void onRerunHistory() {
        QueryHistoryEntry entry = historyTable.getSelectionModel().getSelectedItem();
        if (entry == null) return;
        ActiveConnectionSession session = entry.getConnectionId() != null
                ? context.getConnectionManager().getSession(entry.getConnectionId()).orElse(getSelectedSession())
                : getSelectedSession();
        openSqlTabWithSession(session, entry.getSqlText());
    }

    @FXML public void onToggleHistoryFavorite() {
        QueryHistoryEntry entry = historyTable.getSelectionModel().getSelectedItem();
        if (entry != null) {
            context.getQueryHistoryRepository().toggleFavorite(entry.getId(), !entry.isFavorite());
            onRefreshHistory();
        }
    }

    @FXML public void onDeleteHistoryEntry() {
        QueryHistoryEntry entry = historyTable.getSelectionModel().getSelectedItem();
        if (entry != null) {
            context.getQueryHistoryRepository().delete(entry.getId());
            onRefreshHistory();
        }
    }

    @FXML public void onNextTab() {
        int count = centerTabPane.getTabs().size();
        if (count > 1) {
            int next = (centerTabPane.getSelectionModel().getSelectedIndex() + 1) % count;
            centerTabPane.getSelectionModel().select(next);
        }
    }

    @FXML public void onCloseCurrentTab() {
        Tab t = centerTabPane.getSelectionModel().getSelectedItem();
        if (t != null) centerTabPane.getTabs().remove(t);
    }

    @FXML public void onCloseAllTabs() {
        centerTabPane.getTabs().clear();
    }

    @FXML public void onOpenSettings() {
        new SettingsDialog(context).showAndWait().ifPresent(updated -> {
            for (Tab t : centerTabPane.getTabs()) {
                if (t.getContent() instanceof SqlEditorTab ed) {
                    ed.applyEditorSettings(updated);
                }
            }
            statusInfoLabel.setText("DataForge Studio v1.0.0 • Row Limit: " + updated.getResultRowLimit()
                    + " • Timeout: " + updated.getQueryTimeoutSeconds() + "s");
        });
    }

    @FXML public void onAbout() {
        Alert about = new Alert(Alert.AlertType.INFORMATION);
        about.setTitle("About DataForge Studio");
        about.setHeaderText("DataForge Studio v1.0.0");
        about.setContentText("""
                Professional Database Management & SQL Development Environment
                Repository: https://github.com/maniraja7806-afk/dataforge-studio
                License: MIT License (Copyright 2026 maniraja7806-afk)
                Supported Engines: SQLite, PostgreSQL, MySQL, MariaDB, Microsoft SQL Server
                """);
        about.showAndWait();
    }

    @FXML public void onExit() {
        if (confirmCloseWithPendingTransactions()) {
            context.close();
            Platform.exit();
        }
    }
}
