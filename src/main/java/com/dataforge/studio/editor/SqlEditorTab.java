package com.dataforge.studio.editor;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.model.ExplainPlanResult;
import com.dataforge.studio.model.QueryExecutionResult;
import com.dataforge.studio.model.SavedQuery;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import com.dataforge.studio.results.ResultGridPane;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Popup;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Multi-featured SQL editor pane with syntax highlighting, line numbers,
 * metadata-driven autocomplete, search/replace, formatting, and integrated result viewer.
 */
public class SqlEditorTab extends VBox {

    private static final String[] SQL_KEYWORDS = {
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET",
            "DELETE", "CREATE", "TABLE", "ALTER", "DROP", "ADD", "COLUMN", "INDEX",
            "VIEW", "TRIGGER", "SEQUENCE", "FUNCTION", "PROCEDURE", "JOIN", "INNER",
            "LEFT", "RIGHT", "FULL", "OUTER", "CROSS", "ON", "AS", "DISTINCT",
            "GROUP", "BY", "HAVING", "ORDER", "ASC", "DESC", "LIMIT", "OFFSET",
            "UNION", "ALL", "AND", "OR", "NOT", "IN", "IS", "NULL", "EXISTS",
            "BETWEEN", "LIKE", "ILIKE", "CASE", "WHEN", "THEN", "ELSE", "END",
            "WITH", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "UNIQUE", "CHECK",
            "DEFAULT", "CONSTRAINT", "BEGIN", "COMMIT", "ROLLBACK", "EXPLAIN",
            "PRAGMA", "TRUNCATE", "IF", "AUTOINCREMENT", "AUTO_INCREMENT", "RETURNING"
    };

    private static final String[] SQL_FUNCTIONS = {
            "COUNT", "SUM", "AVG", "MIN", "MAX", "COALESCE", "NULLIF", "LOWER",
            "UPPER", "LENGTH", "SUBSTR", "SUBSTRING", "TRIM", "REPLACE", "ROUND",
            "ABS", "NOW", "CURRENT_TIMESTAMP", "CURRENT_DATE", "CAST", "CONCAT"
    };

    private static final Pattern HIGHLIGHT_PATTERN = Pattern.compile(
            "(?<KEYWORD>\\b(?:" + String.join("|", SQL_KEYWORDS) + ")\\b)"
                    + "|(?<FUNCTION>\\b(?:" + String.join("|", SQL_FUNCTIONS) + ")\\b)"
                    + "|(?<STRING>'([^'\\\\]|\\\\.|'')*')"
                    + "|(?<NUMBER>\\b\\d+(?:\\.\\d+)?\\b)"
                    + "|(?<COMMENT>--[^\\r\\n]*|/\\*(?:.|[\\r\\n])*?\\*/)"
                    + "|(?<OPERATOR>[=<>!+\\-*/(),;])",
            Pattern.CASE_INSENSITIVE
    );

    private final DataForgeContext context;
    private final Tab ownerTab;
    private final CodeArea codeArea = new CodeArea();
    private final Label connectionBadge = new Label();
    private final Label executionBadge = new Label();
    private final HBox findReplaceBar = new HBox(6);
    private final TextField findField = new TextField();
    private final TextField replaceField = new TextField();
    private final TabPane bottomOutputTabs = new TabPane();
    private final TextArea messagesArea = new TextArea();
    private final Popup autocompletePopup = new Popup();
    private final ListView<String> autocompleteList = new ListView<>();

    private ActiveConnectionSession boundSession;
    private File currentFile;
    private SavedQuery savedQuery;
    private Map<String, List<String>> metadataDictionary = Map.of();
    private Consumer<QueryExecutionResult> onExecutionCompleted;
    private Consumer<ExplainPlanResult> onExplainCompleted;

    public SqlEditorTab(DataForgeContext context, Tab ownerTab, ActiveConnectionSession initialSession) {
        this.context = context;
        this.ownerTab = ownerTab;
        this.boundSession = initialSession;

        setSpacing(0);
        buildEditorHeader();
        buildFindReplaceBar();
        buildCodeArea();
        buildAutocomplete();
        buildSplitWorkspace();
        updateConnectionBadge();
        refreshMetadataDictionaryAsync();
        applyEditorSettings(context.getSettings());
    }

    private void buildEditorHeader() {
        HBox bar = new HBox(8);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(5, 8, 5, 8));
        bar.getStyleClass().add("main-toolbar");

        connectionBadge.getStyleClass().add("brand-badge");

        Button runBtn = new Button("Execute");
        runBtn.getStyleClass().add("primary-btn");
        runBtn.setOnAction(e -> executeQueryOrSelection(false));

        Button runScriptBtn = new Button("Execute Script");
        runScriptBtn.setOnAction(e -> executeQueryOrSelection(true));

        Button cancelBtn = new Button("Cancel");
        cancelBtn.setOnAction(e -> cancelRunningQuery());

        Button explainBtn = new Button("Explain");
        explainBtn.setOnAction(e -> runExplain());

        Button formatBtn = new Button("Format SQL");
        formatBtn.setOnAction(e -> formatSql());

        Button saveBtn = new Button("Save Query");
        saveBtn.setOnAction(e -> saveToMetadata());

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        executionBadge.setStyle("-fx-text-fill: #9aa3b2; -fx-font-size: 11.5px;");

        bar.getChildren().addAll(connectionBadge, runBtn, runScriptBtn, cancelBtn,
                explainBtn, formatBtn, saveBtn, spacer, executionBadge);
        getChildren().add(bar);
    }

    private void buildFindReplaceBar() {
        findReplaceBar.setAlignment(Pos.CENTER_LEFT);
        findReplaceBar.setPadding(new Insets(5, 8, 5, 8));
        findReplaceBar.setStyle("-fx-background-color: #20232a; -fx-border-color: transparent transparent #2d313b transparent;");
        findReplaceBar.setVisible(false);
        findReplaceBar.setManaged(false);

        findField.setPromptText("Find...");
        findField.setPrefWidth(180);
        replaceField.setPromptText("Replace with...");
        replaceField.setPrefWidth(180);

        Button nextBtn = new Button("Find Next");
        nextBtn.setOnAction(e -> findNext());
        Button replaceBtn = new Button("Replace");
        replaceBtn.setOnAction(e -> replaceCurrent());
        Button replaceAllBtn = new Button("Replace All");
        replaceAllBtn.setOnAction(e -> replaceAll());
        Button closeBtn = new Button("Close");
        closeBtn.setOnAction(e -> hideFindReplace());

        findReplaceBar.getChildren().addAll(
                new Label("Find:"), findField, nextBtn,
                new Label("Replace:"), replaceField, replaceBtn, replaceAllBtn, closeBtn);
        getChildren().add(findReplaceBar);
    }

    private void buildCodeArea() {
        codeArea.getStyleClass().add("sql-code-area");
        codeArea.setParagraphGraphicFactory(LineNumberFactory.get(codeArea));

        codeArea.textProperty().addListener((obs, oldText, newText) -> {
            codeArea.setStyleSpans(0, computeHighlighting(newText));
        });
        codeArea.caretPositionProperty().addListener((obs, oldPos, newPos) -> highlightMatchingBracket());

        codeArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (new KeyCodeCombination(KeyCode.ENTER, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN).match(event)) {
                event.consume();
                executeQueryOrSelection(true);
            } else if (new KeyCodeCombination(KeyCode.ENTER, KeyCombination.CONTROL_DOWN).match(event)
                    || event.getCode() == KeyCode.F5) {
                event.consume();
                executeQueryOrSelection(false);
            } else if (event.getCode() == KeyCode.ENTER && !autocompletePopup.isShowing()) {
                handleAutoIndent(event);
            } else if (new KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN).match(event)) {
                event.consume();
                showAutocomplete();
            } else if (new KeyCodeCombination(KeyCode.SLASH, KeyCombination.CONTROL_DOWN).match(event)) {
                event.consume();
                toggleLineComments();
            } else if (new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN, KeyCombination.SHIFT_DOWN).match(event)) {
                event.consume();
                formatSql();
            } else if (new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN).match(event)) {
                event.consume();
                showFindReplace(false);
            } else if (new KeyCodeCombination(KeyCode.H, KeyCombination.CONTROL_DOWN).match(event)) {
                event.consume();
                showFindReplace(true);
            } else if (event.getCode() == KeyCode.ESCAPE) {
                autocompletePopup.hide();
                hideFindReplace();
            }
        });

        codeArea.setOnKeyTyped(event -> {
            if (context.getSettings().isAutoCompleteEnabled() && context.getSettings().isAutoCompleteAutoPopup()) {
                String ch = event.getCharacter();
                if (ch != null && (ch.equals(".") || (!ch.isBlank() && Character.isLetter(ch.charAt(0))))) {
                    String prefix = currentWordPrefix();
                    if (ch.equals(".") || prefix.length() >= 2) {
                        showAutocomplete();
                    }
                } else {
                    autocompletePopup.hide();
                }
            }
        });

        ContextMenu ctx = new ContextMenu();
        MenuItem runSel = new MenuItem("Execute Selection / Statement (Ctrl+Enter)");
        runSel.setOnAction(e -> executeQueryOrSelection(false));
        MenuItem fmt = new MenuItem("Format SQL (Ctrl+Shift+F)");
        fmt.setOnAction(e -> formatSql());
        MenuItem toggleCmt = new MenuItem("Toggle Comment (Ctrl+/)");
        toggleCmt.setOnAction(e -> toggleLineComments());
        ctx.getItems().addAll(runSel, fmt, toggleCmt);
        codeArea.setContextMenu(ctx);
    }

    private void buildAutocomplete() {
        autocompleteList.setPrefWidth(260);
        autocompleteList.setPrefHeight(180);
        autocompleteList.setStyle("-fx-background-color: #20232b; -fx-border-color: #3b82f6;");
        autocompletePopup.getContent().add(autocompleteList);
        autocompletePopup.setAutoHide(true);

        autocompleteList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                acceptAutocompleteSelection();
            }
        });
        autocompleteList.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) {
                e.consume();
                acceptAutocompleteSelection();
            } else if (e.getCode() == KeyCode.ESCAPE) {
                autocompletePopup.hide();
            }
        });
    }

    private void buildSplitWorkspace() {
        VirtualizedScrollPane<CodeArea> scrollPane = new VirtualizedScrollPane<>(codeArea);
        messagesArea.setEditable(false);
        messagesArea.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-size: 12px;");

        Tab msgTab = new Tab("Messages", messagesArea);
        msgTab.setClosable(false);
        bottomOutputTabs.getTabs().add(msgTab);

        SplitPane split = new SplitPane(scrollPane, bottomOutputTabs);
        split.setOrientation(Orientation.VERTICAL);
        split.setDividerPositions(0.52);
        VBox.setVgrow(split, Priority.ALWAYS);
        getChildren().add(split);
    }

    public void setBoundSession(ActiveConnectionSession session) {
        this.boundSession = session;
        updateConnectionBadge();
        refreshMetadataDictionaryAsync();
    }

    public ActiveConnectionSession getBoundSession() {
        return boundSession;
    }

    public void setSqlText(String sql) {
        codeArea.replaceText(sql == null ? "" : sql);
    }

    public String getSqlText() {
        return codeArea.getText();
    }

    public void insertTextAtCaret(String text) {
        codeArea.insertText(codeArea.getCaretPosition(), text);
        codeArea.requestFocus();
    }

    public void setSavedQuery(SavedQuery sq) {
        this.savedQuery = sq;
        if (sq != null && sq.getName() != null) {
            ownerTab.setText(sq.getName());
        }
    }

    public void setOnExecutionCompleted(Consumer<QueryExecutionResult> listener) {
        this.onExecutionCompleted = listener;
    }

    public void setOnExplainCompleted(Consumer<ExplainPlanResult> listener) {
        this.onExplainCompleted = listener;
    }

    public void applyEditorSettings(AppSettings s) {
        if (s == null) return;
        codeArea.setStyle(String.format("-fx-font-family: '%s', 'Consolas', monospace; -fx-font-size: %dpx;",
                s.getEditorFontFamily(), s.getEditorFontSize()));
    }

    public void updateConnectionBadge() {
        if (boundSession != null && boundSession.isConnected()) {
            connectionBadge.setText(boundSession.getProfile().getName()
                    + " [" + boundSession.getEngine().getDisplayName()
                    + " • " + (boundSession.getActiveDatabase() == null || boundSession.getActiveDatabase().isBlank()
                    ? "default" : boundSession.getActiveDatabase()) + "]");
        } else {
            connectionBadge.setText("No Active Connection");
        }
    }

    public void refreshMetadataDictionaryAsync() {
        ActiveConnectionSession session = this.boundSession;
        if (session == null || !session.isConnected()) {
            metadataDictionary = Map.of();
            return;
        }
        context.getBackgroundExecutor().submit(() -> {
            try {
                Map<String, List<String>> dict = context.getMetadataService().loadAutocompleteDictionary(
                        session, session.getActiveDatabase(), session.getActiveSchema());
                Platform.runLater(() -> this.metadataDictionary = dict);
            } catch (Exception ignored) {
            }
        });
    }

    public void executeQueryOrSelection(boolean fullScript) {
        if (boundSession == null || !boundSession.isConnected()) {
            Alert alert = new Alert(Alert.AlertType.WARNING,
                    "This editor tab is not bound to an active database connection. Connect and select a connection first.",
                    ButtonType.OK);
            alert.showAndWait();
            return;
        }

        String selected = codeArea.getSelectedText();
        String sqlToRun;
        if (!fullScript && selected != null && !selected.isBlank()) {
            sqlToRun = selected;
        } else if (!fullScript) {
            sqlToRun = extractStatementAtCaret();
        } else {
            sqlToRun = codeArea.getText();
        }

        if (sqlToRun == null || sqlToRun.isBlank()) {
            return;
        }

        // Check for destructive statements and require explicit user confirmation
        List<String> statements = context.getSqlAnalysisService().splitStatements(sqlToRun);
        for (String stmt : statements) {
            SqlAnalysisService.SqlInspection inspection = context.getSqlAnalysisService().inspect(stmt);
            if (inspection.destructive()) {
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                        inspection.destructiveReason() + "\n\nStatement:\n" + stmt + "\n\nProceed?",
                        ButtonType.YES, ButtonType.NO);
                confirm.setTitle("Confirm Destructive SQL");
                confirm.setHeaderText("Potentially Destructive SQL Detected");
                if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                    executionBadge.setText("Execution cancelled by user");
                    return;
                }
            }
        }

        executionBadge.setText("Running...");
        final ActiveConnectionSession targetSession = boundSession;
        final AppSettings settings = context.getSettings();

        context.getBackgroundExecutor().submit(() -> {
            QueryExecutionResult result = context.getQueryExecutionService().executeSql(
                    targetSession,
                    sqlToRun,
                    settings.getQueryTimeoutSeconds(),
                    settings.getResultRowLimit());

            Platform.runLater(() -> renderExecutionResult(targetSession, result));
        });
    }

    private void renderExecutionResult(ActiveConnectionSession session, QueryExecutionResult result) {
        bottomOutputTabs.getTabs().clear();

        for (int i = 0; i < result.getResultGrids().size(); i++) {
            QueryExecutionResult.ResultGrid grid = result.getResultGrids().get(i);
            ResultGridPane gridPane = new ResultGridPane(
                    context, grid, session,
                    result.getSourceSchemaName(), result.getSourceTableName());
            String title = result.getResultGrids().size() == 1
                    ? "Results (" + grid.getRows().size() + ")"
                    : "Result " + (i + 1) + " (" + grid.getRows().size() + ")";
            Tab resultTab = new Tab(title, gridPane);
            resultTab.setClosable(false);
            bottomOutputTabs.getTabs().add(resultTab);
        }

        StringBuilder msg = new StringBuilder();
        if (result.isSuccess()) {
            msg.append("Query succeeded in ").append(result.getDurationMs()).append(" ms.\n");
            msg.append("Rows affected: ").append(result.getTotalRowsAffected()).append("\n\n");
        } else {
            msg.append("ERROR: ").append(result.getErrorMessage()).append("\n");
            if (result.getSqlState() != null) {
                msg.append("SQLState: ").append(result.getSqlState())
                        .append(" | Vendor Error Code: ").append(result.getErrorCode()).append("\n\n");
            }
        }
        for (String m : result.getMessages()) {
            msg.append(m).append("\n");
        }
        messagesArea.setText(msg.toString());
        Tab msgTab = new Tab("Messages", messagesArea);
        msgTab.setClosable(false);
        bottomOutputTabs.getTabs().add(msgTab);

        if (result.isSuccess() && !result.getResultGrids().isEmpty()) {
            bottomOutputTabs.getSelectionModel().select(0);
        } else {
            bottomOutputTabs.getSelectionModel().select(msgTab);
        }

        executionBadge.setText(result.isSuccess()
                ? String.format("%s • %d ms • %d result set(s)", result.getQueryType(),
                result.getDurationMs(), result.getResultGrids().size())
                : "Failed (" + result.getDurationMs() + " ms)");

        if (onExecutionCompleted != null) {
            onExecutionCompleted.accept(result);
        }
    }

    public void cancelRunningQuery() {
        if (boundSession != null && boundSession.cancelRunningQuery()) {
            executionBadge.setText("Cancellation requested...");
        }
    }

    public void runExplain() {
        if (boundSession == null || !boundSession.isConnected()) {
            return;
        }
        String sql = codeArea.getSelectedText();
        if (sql == null || sql.isBlank()) {
            sql = extractStatementAtCaret();
        }
        if (sql.isBlank()) return;

        final String targetSql = sql;
        final ActiveConnectionSession session = boundSession;
        context.getBackgroundExecutor().submit(() -> {
            ExplainPlanResult plan = context.getQueryExecutionService().explainQuery(session, targetSql);
            Platform.runLater(() -> {
                StringBuilder sb = new StringBuilder();
                sb.append("EXPLAIN SQL: ").append(plan.getExplainSql()).append("\n");
                sb.append("Explain Duration: ").append(plan.getExplainDurationMs()).append(" ms\n\n");
                if (plan.isSupported()) {
                    sb.append(plan.getRawPlanText());
                } else {
                    sb.append(plan.getWarningMessage());
                }
                messagesArea.setText(sb.toString());
                if (onExplainCompleted != null) {
                    onExplainCompleted.accept(plan);
                }
            });
        });
    }

    public void formatSql() {
        String text = codeArea.getText();
        if (text == null || text.isBlank()) return;
        AppSettings s = context.getSettings();
        String formatted = context.getSqlFormatter().format(text, s.getFormattingStyle(), s.getTabSize());
        codeArea.replaceText(formatted);
    }

    public void toggleLineComments() {
        int startPara = codeArea.getCurrentParagraph();
        String line = codeArea.getText(startPara);
        int paraStart = codeArea.getAbsolutePosition(startPara, 0);
        int paraEnd = paraStart + line.length();
        if (line.trim().startsWith("--")) {
            int idx = line.indexOf("--");
            String updated = line.substring(0, idx) + line.substring(idx + (line.length() > idx + 2 && line.charAt(idx + 2) == ' ' ? 3 : 2));
            codeArea.replaceText(paraStart, paraEnd, updated);
        } else {
            codeArea.replaceText(paraStart, paraEnd, "-- " + line);
        }
    }

    public void saveToFile() {
        if (currentFile == null) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save SQL File");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQL Files", "*.sql"));
            chooser.setInitialFileName(ownerTab.getText().replaceAll("[^a-zA-Z0-9._-]", "_") + ".sql");
            File selected = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
            if (selected == null) return;
            currentFile = selected;
        }
        try {
            Files.writeString(currentFile.toPath(), codeArea.getText(), StandardCharsets.UTF_8);
            ownerTab.setText(currentFile.getName());
            executionBadge.setText("Saved " + currentFile.getName());
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to save file: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    public void saveToMetadata() {
        TextInputDialog dialog = new TextInputDialog(
                savedQuery != null ? savedQuery.getName() : ownerTab.getText());
        dialog.setTitle("Save Query");
        dialog.setHeaderText("Save SQL query to DataForge Studio library");
        dialog.setContentText("Query name:");
        Optional<String> nameOpt = dialog.showAndWait();
        if (nameOpt.isEmpty() || nameOpt.get().isBlank()) return;

        SavedQuery sq = savedQuery != null ? savedQuery : new SavedQuery();
        sq.setName(nameOpt.get().trim());
        sq.setSqlText(codeArea.getText());
        if (boundSession != null && boundSession.getProfile().getId() > 0) {
            sq.setConnectionId(boundSession.getProfile().getId());
        }
        this.savedQuery = context.getSavedQueryRepository().save(sq);
        ownerTab.setText(this.savedQuery.getName());
        executionBadge.setText("Saved query '" + this.savedQuery.getName() + "'");
    }

    public void showFindReplace(boolean withReplace) {
        findReplaceBar.setVisible(true);
        findReplaceBar.setManaged(true);
        replaceField.setVisible(withReplace);
        replaceField.setManaged(withReplace);
        findField.requestFocus();
    }

    private void hideFindReplace() {
        findReplaceBar.setVisible(false);
        findReplaceBar.setManaged(false);
        codeArea.requestFocus();
    }

    private void findNext() {
        String query = findField.getText();
        if (query == null || query.isEmpty()) return;
        String text = codeArea.getText();
        int from = codeArea.getCaretPosition();
        int idx = text.toLowerCase().indexOf(query.toLowerCase(), from);
        if (idx < 0 && from > 0) {
            idx = text.toLowerCase().indexOf(query.toLowerCase());
        }
        if (idx >= 0) {
            codeArea.selectRange(idx, idx + query.length());
        }
    }

    private void replaceCurrent() {
        String sel = codeArea.getSelectedText();
        String query = findField.getText();
        if (query != null && !query.isEmpty() && sel.equalsIgnoreCase(query)) {
            codeArea.replaceSelection(replaceField.getText() == null ? "" : replaceField.getText());
        }
        findNext();
    }

    private void replaceAll() {
        String query = findField.getText();
        if (query == null || query.isEmpty()) return;
        String replacement = replaceField.getText() == null ? "" : replaceField.getText();
        codeArea.replaceText(codeArea.getText().replace(query, replacement));
    }

    private String extractStatementAtCaret() {
        String full = codeArea.getText();
        if (full == null || full.isBlank()) return "";
        int caret = Math.min(codeArea.getCaretPosition(), full.length());
        int start = full.lastIndexOf(';', Math.max(0, caret - 1));
        start = start < 0 ? 0 : start + 1;
        int end = full.indexOf(';', caret);
        end = end < 0 ? full.length() : end;
        return full.substring(start, end).trim();
    }

    private void handleAutoIndent(KeyEvent event) {
        int para = codeArea.getCurrentParagraph();
        String line = codeArea.getText(para);
        StringBuilder indent = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ' ' || c == '\t') indent.append(c);
            else break;
        }
        if (line.trim().endsWith("(")) {
            indent.append(" ".repeat(Math.max(2, context.getSettings().getTabSize())));
        }
        if (indent.length() > 0) {
            event.consume();
            codeArea.replaceSelection("\n" + indent);
        }
    }

    public void triggerAutocomplete() {
        showAutocomplete();
    }

    private void highlightMatchingBracket() {
        String text = codeArea.getText();
        StyleSpans<Collection<String>> base = computeHighlighting(text);
        int caret = codeArea.getCaretPosition();
        int bracketPos = -1;
        if (caret > 0 && isBracket(text.charAt(caret - 1))) {
            bracketPos = caret - 1;
        } else if (caret < text.length() && isBracket(text.charAt(caret))) {
            bracketPos = caret;
        }
        if (bracketPos < 0) {
            codeArea.setStyleSpans(0, base);
            return;
        }
        int matchPos = findMatchingBracket(text, bracketPos);
        if (matchPos >= 0) {
            codeArea.setStyleSpans(0, base);
            codeArea.setStyle(bracketPos, bracketPos + 1, List.of("bracket-match"));
            codeArea.setStyle(matchPos, matchPos + 1, List.of("bracket-match"));
        } else {
            codeArea.setStyleSpans(0, base);
        }
    }

    private boolean isBracket(char c) {
        return c == '(' || c == ')' || c == '[' || c == ']';
    }

    private int findMatchingBracket(String text, int pos) {
        char ch = text.charAt(pos);
        char open = (ch == '(' || ch == ')') ? '(' : '[';
        char close = open == '(' ? ')' : ']';
        int dir = (ch == open) ? 1 : -1;
        int depth = 0;
        for (int i = pos; i >= 0 && i < text.length(); i += dir) {
            char cur = text.charAt(i);
            if (cur == open) depth += dir;
            else if (cur == close) depth -= dir;
            if (depth == 0) return i;
        }
        return -1;
    }

    private void showAutocomplete() {
        String prefix = currentWordPrefix();
        String lower = prefix.toLowerCase();
        Set<String> suggestions = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

        // If user typed "tableName.", suggest columns of that table
        int caret = codeArea.getCaretPosition();
        String beforeCaret = codeArea.getText().substring(0, caret);
        int dotIdx = beforeCaret.lastIndexOf('.');
        if (dotIdx > 0 && dotIdx >= beforeCaret.length() - prefix.length() - 1) {
            int tblStart = dotIdx - 1;
            while (tblStart >= 0 && (Character.isLetterOrDigit(beforeCaret.charAt(tblStart)) || beforeCaret.charAt(tblStart) == '_')) {
                tblStart--;
            }
            String tableOrAlias = beforeCaret.substring(tblStart + 1, dotIdx);
            for (Map.Entry<String, List<String>> e : metadataDictionary.entrySet()) {
                if (e.getKey().equalsIgnoreCase(tableOrAlias)) {
                    for (String col : e.getValue()) {
                        if (col.toLowerCase().startsWith(lower)) suggestions.add(col);
                    }
                }
            }
        } else {
            for (String table : metadataDictionary.keySet()) {
                if (table.toLowerCase().startsWith(lower)) suggestions.add(table);
                for (String col : metadataDictionary.getOrDefault(table, List.of())) {
                    if (col.toLowerCase().startsWith(lower)) suggestions.add(col);
                }
            }
            for (String kw : SQL_KEYWORDS) {
                if (kw.toLowerCase().startsWith(lower)) suggestions.add(kw);
            }
            for (String fn : SQL_FUNCTIONS) {
                if (fn.toLowerCase().startsWith(lower)) suggestions.add(fn + "()");
            }
        }

        if (suggestions.isEmpty()) {
            autocompletePopup.hide();
            return;
        }

        autocompleteList.getItems().setAll(new ArrayList<>(suggestions));
        autocompleteList.getSelectionModel().selectFirst();
        codeArea.getCaretBounds().ifPresent(bounds ->
                autocompletePopup.show(codeArea, bounds.getMinX(), bounds.getMaxY() + 2));
    }

    private void acceptAutocompleteSelection() {
        String chosen = autocompleteList.getSelectionModel().getSelectedItem();
        if (chosen == null) {
            autocompletePopup.hide();
            return;
        }
        String prefix = currentWordPrefix();
        int caret = codeArea.getCaretPosition();
        codeArea.replaceText(caret - prefix.length(), caret, chosen);
        autocompletePopup.hide();
        codeArea.requestFocus();
    }

    private String currentWordPrefix() {
        int caret = codeArea.getCaretPosition();
        String text = codeArea.getText();
        int start = caret;
        while (start > 0) {
            char c = text.charAt(start - 1);
            if (Character.isLetterOrDigit(c) || c == '_') {
                start--;
            } else {
                break;
            }
        }
        return text.substring(start, caret);
    }

    private static StyleSpans<Collection<String>> computeHighlighting(String text) {
        Matcher matcher = HIGHLIGHT_PATTERN.matcher(text);
        int lastKwEnd = 0;
        StyleSpansBuilder<Collection<String>> spansBuilder = new StyleSpansBuilder<>();
        while (matcher.find()) {
            String styleClass =
                    matcher.group("KEYWORD") != null ? "sql-keyword" :
                            matcher.group("FUNCTION") != null ? "sql-function" :
                                    matcher.group("STRING") != null ? "sql-string" :
                                            matcher.group("NUMBER") != null ? "sql-number" :
                                                    matcher.group("COMMENT") != null ? "sql-comment" :
                                                            matcher.group("OPERATOR") != null ? "sql-operator" :
                                                                    null;
            spansBuilder.add(Collections.emptyList(), matcher.start() - lastKwEnd);
            spansBuilder.add(Collections.singleton(styleClass), matcher.end() - matcher.start());
            lastKwEnd = matcher.end();
        }
        spansBuilder.add(Collections.emptyList(), text.length() - lastKwEnd);
        return spansBuilder.create();
    }
}
