package com.dataforge.studio.diagram;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.model.ColumnMetadata;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.ForeignKeyMetadata;
import com.dataforge.studio.model.SchemaDiagramModel;
import com.dataforge.studio.model.TableMetadata;
import com.dataforge.studio.service.DataForgeContext;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.CubicCurve;
import javafx.scene.shape.Polygon;
import javafx.stage.FileChooser;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Interactive ER Diagram Designer built from real database metadata and foreign keys,
 * supporting drag positioning, zoom/pan, manual relationships, layout persistence, and PNG/SVG export.
 */
public class ErDiagramPane extends VBox {

    private static class EntityCard extends VBox {
        final TableMetadata table;
        double dragDeltaX;
        double dragDeltaY;

        EntityCard(TableMetadata table) {
            this.table = table;
            getStyleClass().add("diagram-entity-card");
            setPrefWidth(230);

            Label title = new Label(table.getName());
            title.setStyle("-fx-text-fill: #f1f5f9; -fx-font-weight: bold; -fx-font-size: 12.5px;");
            HBox header = new HBox(title);
            header.getStyleClass().add("diagram-entity-header");
            getChildren().add(header);

            VBox colsBox = new VBox(3);
            colsBox.setPadding(new Insets(6, 8, 8, 8));
            for (ColumnMetadata col : table.getColumns()) {
                String prefix = col.isPrimaryKey() ? "PK " : isFkCol(table, col.getName()) ? "FK " : "   ";
                String color = col.isPrimaryKey() ? "#fbbf24" : isFkCol(table, col.getName()) ? "#60a5fa" : "#cbd5e1";
                Label colLbl = new Label(prefix + col.getName() + " : " + col.getFormattedType());
                colLbl.setStyle("-fx-text-fill: " + color + "; -fx-font-family: 'Consolas', monospace; -fx-font-size: 11px;");
                colsBox.getChildren().add(colLbl);
            }
            getChildren().add(colsBox);
        }

        private boolean isFkCol(TableMetadata table, String colName) {
            return table.getForeignKeys().stream().anyMatch(f -> f.getSourceColumn().equalsIgnoreCase(colName));
        }
    }

    private final DataForgeContext context;
    private final ActiveConnectionSession session;
    private final String schemaName;

    private final Pane diagramWorld = new Pane();
    private final Group zoomGroup = new Group(diagramWorld);
    private final ScrollPane scrollPane = new ScrollPane(zoomGroup);
    private final Label zoomLabel = new Label("100%");

    private final Map<String, EntityCard> entityCards = new LinkedHashMap<>();
    private final List<ForeignKeyMetadata> relationships = new ArrayList<>();
    private final List<ForeignKeyMetadata> manualRelationships = new ArrayList<>();
    private final List<javafx.scene.Node> connectorNodes = new ArrayList<>();
    private double zoomFactor = 1.0;
    private Long savedDiagramId = 0L;

    public ErDiagramPane(DataForgeContext context, ActiveConnectionSession session, String schemaName) {
        this.context = context;
        this.session = session;
        this.schemaName = schemaName;

        setSpacing(6);
        setPadding(new Insets(6));
        buildToolbar();
        buildCanvas();
        loadFromMetadataAsync();
    }

    private void buildToolbar() {
        HBox bar = new HBox(8);
        bar.setAlignment(Pos.CENTER_LEFT);

        Button refreshBtn = new Button("Sync Metadata");
        refreshBtn.setOnAction(e -> loadFromMetadataAsync());

        Button arrangeBtn = new Button("Auto Arrange");
        arrangeBtn.setOnAction(e -> autoArrangeEntities());

        Button addTableBtn = new Button("+ Add Table");
        addTableBtn.setOnAction(e -> addTablePrompt());

        Button addRelBtn = new Button("+ Add Relationship");
        addRelBtn.setOnAction(e -> addManualRelationshipPrompt());

        Button zoomOutBtn = new Button("-");
        zoomOutBtn.setOnAction(e -> setZoom(zoomFactor - 0.1));
        Button zoomInBtn = new Button("+");
        zoomInBtn.setOnAction(e -> setZoom(zoomFactor + 0.1));

        Button saveLayoutBtn = new Button("Save Layout");
        saveLayoutBtn.setOnAction(e -> saveLayout());

        Button exportPngBtn = new Button("Export PNG");
        exportPngBtn.setOnAction(e -> exportPng());

        Button exportSvgBtn = new Button("Export SVG");
        exportSvgBtn.setOnAction(e -> exportSvg());

        bar.getChildren().addAll(
                refreshBtn, arrangeBtn, addTableBtn, addRelBtn,
                new Label("Zoom:"), zoomOutBtn, zoomLabel, zoomInBtn,
                saveLayoutBtn, exportPngBtn, exportSvgBtn
        );
        getChildren().add(bar);
    }

    private void buildCanvas() {
        diagramWorld.getStyleClass().add("diagram-canvas");
        diagramWorld.setPrefSize(2200, 1500);
        scrollPane.setPannable(true);
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        scrollPane.setOnScroll(e -> {
            if (e.isControlDown()) {
                e.consume();
                setZoom(zoomFactor + (e.getDeltaY() > 0 ? 0.1 : -0.1));
            }
        });
        getChildren().add(scrollPane);
    }

    private void setZoom(double newZoom) {
        zoomFactor = Math.max(0.4, Math.min(2.0, newZoom));
        diagramWorld.setScaleX(zoomFactor);
        diagramWorld.setScaleY(zoomFactor);
        zoomLabel.setText(Math.round(zoomFactor * 100) + "%");
    }

    private void loadFromMetadataAsync() {
        context.getBackgroundExecutor().submit(() -> {
            try {
                List<DatabaseObject> tables = context.getMetadataService().getTables(
                        session, session.getActiveDatabase(), schemaName);
                List<TableMetadata> fullTables = new ArrayList<>();
                for (DatabaseObject t : tables) {
                    fullTables.add(context.getMetadataService().inspectTable(
                            session, session.getActiveDatabase(), schemaName, t.getName()));
                }
                Optional<SchemaDiagramModel> savedOpt = session.getProfile().getId() > 0
                        ? context.getDiagramRepository().findByConnectionAndSchema(
                        session.getProfile().getId(), schemaName)
                        : Optional.empty();
                Platform.runLater(() -> renderDiagram(fullTables, savedOpt.orElse(null)));
            } catch (Exception ex) {
                Platform.runLater(() -> new Alert(Alert.AlertType.ERROR,
                        "Failed to build ER diagram: " + ex.getMessage(), ButtonType.OK).showAndWait());
            }
        });
    }

    private void renderDiagram(List<TableMetadata> tables, SchemaDiagramModel saved) {
        diagramWorld.getChildren().clear();
        entityCards.clear();
        relationships.clear();
        manualRelationships.clear();

        Map<String, SchemaDiagramModel.EntityLayout> savedCoords = new LinkedHashMap<>();
        if (saved != null) {
            this.savedDiagramId = saved.getId();
            saved.getEntities().forEach(el -> savedCoords.put(el.getTableName(), el));
            manualRelationships.addAll(saved.getManualRelationships());
        }

        int idx = 0;
        for (TableMetadata t : tables) {
            EntityCard card = createDraggableCard(t);
            SchemaDiagramModel.EntityLayout pos = savedCoords.get(t.getName());
            if (pos != null) {
                card.setLayoutX(pos.getX());
                card.setLayoutY(pos.getY());
            } else {
                int col = idx % 4;
                int row = idx / 4;
                card.setLayoutX(40 + col * 290);
                card.setLayoutY(40 + row * 260);
            }
            entityCards.put(t.getName(), card);
            diagramWorld.getChildren().add(card);
            relationships.addAll(t.getForeignKeys());
            idx++;
        }
        relationships.addAll(manualRelationships);

        Platform.runLater(this::redrawConnectors);
    }

    private EntityCard createDraggableCard(TableMetadata table) {
        EntityCard card = new EntityCard(table);
        card.setOnMousePressed(e -> {
            card.dragDeltaX = card.getLayoutX() - e.getSceneX() / zoomFactor;
            card.dragDeltaY = card.getLayoutY() - e.getSceneY() / zoomFactor;
            card.toFront();
            e.consume();
        });
        card.setOnMouseDragged(e -> {
            double x = Math.max(10, e.getSceneX() / zoomFactor + card.dragDeltaX);
            double y = Math.max(10, e.getSceneY() / zoomFactor + card.dragDeltaY);
            card.setLayoutX(x);
            card.setLayoutY(y);
            redrawConnectors();
            e.consume();
        });
        return card;
    }

    private void redrawConnectors() {
        diagramWorld.getChildren().removeAll(connectorNodes);
        connectorNodes.clear();

        for (ForeignKeyMetadata fk : relationships) {
            EntityCard src = findCardIgnoreCase(fk.getSourceTable());
            EntityCard tgt = findCardIgnoreCase(fk.getTargetTable());
            if (src == null || tgt == null) continue;

            double srcX = src.getLayoutX() + src.getWidth();
            double srcY = src.getLayoutY() + Math.max(40, src.getHeight() / 2);
            double tgtX = tgt.getLayoutX();
            double tgtY = tgt.getLayoutY() + Math.max(40, tgt.getHeight() / 2);

            if (src.getLayoutX() > tgt.getLayoutX() + tgt.getWidth()) {
                srcX = src.getLayoutX();
                tgtX = tgt.getLayoutX() + tgt.getWidth();
            }

            double ctrlOffset = Math.max(50, Math.abs(tgtX - srcX) * 0.45);
            double c1x = srcX < tgtX ? srcX + ctrlOffset : srcX - ctrlOffset;
            double c2x = srcX < tgtX ? tgtX - ctrlOffset : tgtX + ctrlOffset;

            CubicCurve curve = new CubicCurve(srcX, srcY, c1x, srcY, c2x, tgtY, tgtX, tgtY);
            curve.setStroke(Color.web("#60a5fa"));
            curve.setStrokeWidth(1.8);
            curve.setFill(Color.TRANSPARENT);

            double dir = tgtX >= srcX ? -1 : 1;
            Polygon arrow = new Polygon(
                    tgtX, tgtY,
                    tgtX + dir * 9, tgtY - 5,
                    tgtX + dir * 9, tgtY + 5
            );
            arrow.setFill(Color.web("#60a5fa"));

            connectorNodes.add(curve);
            connectorNodes.add(arrow);
            diagramWorld.getChildren().add(0, arrow);
            diagramWorld.getChildren().add(0, curve);
        }
    }

    private EntityCard findCardIgnoreCase(String name) {
        if (name == null) return null;
        for (Map.Entry<String, EntityCard> e : entityCards.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        }
        return null;
    }

    private void autoArrangeEntities() {
        int idx = 0;
        for (EntityCard card : entityCards.values()) {
            int col = idx % 4;
            int row = idx / 4;
            card.setLayoutX(40 + col * 290);
            card.setLayoutY(40 + row * 260);
            idx++;
        }
        redrawConnectors();
    }

    private void addTablePrompt() {
        try {
            List<DatabaseObject> all = context.getMetadataService().getTables(
                    session, session.getActiveDatabase(), schemaName);
            List<String> available = all.stream()
                    .map(DatabaseObject::getName)
                    .filter(n -> !entityCards.containsKey(n))
                    .toList();
            if (available.isEmpty()) {
                new Alert(Alert.AlertType.INFORMATION, "All tables in this schema are already in the diagram.", ButtonType.OK).showAndWait();
                return;
            }
            ComboBox<String> box = new ComboBox<>();
            box.getItems().addAll(available);
            box.getSelectionModel().selectFirst();
            Dialog<String> dlg = new Dialog<>();
            dlg.setTitle("Add Table to ER Diagram");
            dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
            dlg.getDialogPane().setContent(new VBox(8, new Label("Select table:"), box));
            dlg.setResultConverter(b -> b == ButtonType.OK ? box.getValue() : null);
            Optional<String> chosen = dlg.showAndWait();
            if (chosen.isPresent()) {
                TableMetadata meta = context.getMetadataService().inspectTable(
                        session, session.getActiveDatabase(), schemaName, chosen.get());
                EntityCard card = createDraggableCard(meta);
                card.setLayoutX(60);
                card.setLayoutY(60);
                entityCards.put(meta.getName(), card);
                diagramWorld.getChildren().add(card);
                relationships.addAll(meta.getForeignKeys());
                Platform.runLater(this::redrawConnectors);
            }
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to add table: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void addManualRelationshipPrompt() {
        if (entityCards.size() < 2) return;
        Dialog<ForeignKeyMetadata> dlg = new Dialog<>();
        dlg.setTitle("Add Diagram Relationship");
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        ComboBox<String> srcBox = new ComboBox<>();
        srcBox.getItems().addAll(entityCards.keySet());
        srcBox.getSelectionModel().select(0);

        ComboBox<String> tgtBox = new ComboBox<>();
        tgtBox.getItems().addAll(entityCards.keySet());
        tgtBox.getSelectionModel().select(Math.min(1, entityCards.size() - 1));

        GridPane gp = new GridPane();
        gp.setHgap(10);
        gp.setVgap(8);
        gp.setPadding(new Insets(10));
        gp.add(new Label("Source Table (FK):"), 0, 0);
        gp.add(srcBox, 1, 0);
        gp.add(new Label("Target Table (PK):"), 0, 1);
        gp.add(tgtBox, 1, 1);
        dlg.getDialogPane().setContent(gp);

        dlg.setResultConverter(btn -> {
            if (btn != ButtonType.OK) return null;
            ForeignKeyMetadata fk = new ForeignKeyMetadata();
            fk.setSourceTable(srcBox.getValue());
            fk.setTargetTable(tgtBox.getValue());
            fk.setSourceColumn("fk");
            fk.setTargetColumn("id");
            return fk;
        });

        dlg.showAndWait().ifPresent(fk -> {
            manualRelationships.add(fk);
            relationships.add(fk);
            redrawConnectors();
        });
    }

    private void saveLayout() {
        if (session.getProfile().getId() <= 0) {
            new Alert(Alert.AlertType.INFORMATION, "Save connection profile first to persist ER diagram layouts.", ButtonType.OK).showAndWait();
            return;
        }
        SchemaDiagramModel model = new SchemaDiagramModel();
        model.setId(savedDiagramId);
        model.setName(session.getProfile().getName() + " Diagram");
        model.setConnectionId(session.getProfile().getId());
        model.setSchemaName(schemaName);
        for (EntityCard card : entityCards.values()) {
            model.getEntities().add(new SchemaDiagramModel.EntityLayout(
                    schemaName, card.table.getName(), card.getLayoutX(), card.getLayoutY()));
        }
        model.getManualRelationships().addAll(manualRelationships);
        SchemaDiagramModel saved = context.getDiagramRepository().save(model);
        this.savedDiagramId = saved.getId();
        new Alert(Alert.AlertType.INFORMATION, "Diagram layout saved.", ButtonType.OK).showAndWait();
    }

    private void exportPng() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export ER Diagram as PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG Image", "*.png"));
        chooser.setInitialFileName("er_diagram.png");
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) return;
        try {
            WritableImage img = diagramWorld.snapshot(new SnapshotParameters(), null);
            ImageIO.write(SwingFXUtils.fromFXImage(img, null), "png", file);
            new Alert(Alert.AlertType.INFORMATION, "Exported PNG to " + file.getAbsolutePath(), ButtonType.OK).showAndWait();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to export PNG: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private void exportSvg() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export ER Diagram as SVG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SVG Vector", "*.svg"));
        chooser.setInitialFileName("er_diagram.svg");
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) return;

        try {
            StringBuilder svg = new StringBuilder();
            svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"2200\" height=\"1500\" style=\"background:#14161b;font-family:Consolas,monospace;\">\n");
            for (ForeignKeyMetadata fk : relationships) {
                EntityCard src = findCardIgnoreCase(fk.getSourceTable());
                EntityCard tgt = findCardIgnoreCase(fk.getTargetTable());
                if (src == null || tgt == null) continue;
                double x1 = src.getLayoutX() + src.getWidth();
                double y1 = src.getLayoutY() + Math.max(40, src.getHeight() / 2);
                double x2 = tgt.getLayoutX();
                double y2 = tgt.getLayoutY() + Math.max(40, tgt.getHeight() / 2);
                svg.append(String.format(
                        "<line x1=\"%.1f\" y1=\"%.1f\" x2=\"%.1f\" y2=\"%.1f\" stroke=\"#60a5fa\" stroke-width=\"2\"/>\n",
                        x1, y1, x2, y2));
            }
            for (EntityCard card : entityCards.values()) {
                double x = card.getLayoutX();
                double y = card.getLayoutY();
                double w = Math.max(230, card.getWidth());
                double h = Math.max(80, card.getHeight());
                svg.append(String.format(
                        "<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" rx=\"5\" fill=\"#20242c\" stroke=\"#384050\"/>\n",
                        x, y, w, h));
                svg.append(String.format(
                        "<text x=\"%.1f\" y=\"%.1f\" fill=\"#f1f5f9\" font-size=\"13\" font-weight=\"bold\">%s</text>\n",
                        x + 10, y + 20, escapeXml(card.table.getName())));
                int cy = 40;
                for (ColumnMetadata col : card.table.getColumns()) {
                    String prefix = col.isPrimaryKey() ? "PK " : "";
                    svg.append(String.format(
                            "<text x=\"%.1f\" y=\"%.1f\" fill=\"#cbd5e1\" font-size=\"11\">%s%s : %s</text>\n",
                            x + 10, y + cy, prefix, escapeXml(col.getName()), escapeXml(col.getFormattedType())));
                    cy += 16;
                }
            }
            svg.append("</svg>\n");
            Files.writeString(file.toPath(), svg.toString(), StandardCharsets.UTF_8);
            new Alert(Alert.AlertType.INFORMATION, "Exported SVG to " + file.getAbsolutePath(), ButtonType.OK).showAndWait();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Failed to export SVG: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
