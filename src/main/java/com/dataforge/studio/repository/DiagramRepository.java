package com.dataforge.studio.repository;

import com.dataforge.studio.model.SchemaDiagramModel;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;

/**
 * Persists ER diagram entity positions and manual relationships as JSON in SQLite.
 */
public class DiagramRepository {

    private final MetadataDatabase database;
    private final ObjectMapper mapper;

    public DiagramRepository(MetadataDatabase database) {
        this.database = database;
        this.mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    public Optional<SchemaDiagramModel> findByConnectionAndSchema(long connectionId, String schemaName) {
        String sql = "SELECT * FROM schema_diagrams WHERE connection_id = ? AND schema_name = ? ORDER BY id DESC LIMIT 1";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, connectionId);
            ps.setString(2, schemaName == null ? "" : schemaName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String json = rs.getString("layout_json");
                    SchemaDiagramModel model = mapper.readValue(json, SchemaDiagramModel.class);
                    model.setId(rs.getLong("id"));
                    return Optional.of(model);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load ER diagram layout", e);
        }
        return Optional.empty();
    }

    public SchemaDiagramModel save(SchemaDiagramModel model) {
        model.setUpdatedAt(Instant.now());
        try {
            String json = mapper.writeValueAsString(model);
            if (model.getId() <= 0) {
                String sql = """
                        INSERT INTO schema_diagrams(name, connection_id, schema_name, layout_json, updated_at)
                        VALUES (?, ?, ?, ?, ?)
                        """;
                try (Connection conn = database.openConnection();
                     PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, model.getName() == null ? "ER Diagram" : model.getName());
                    if (model.getConnectionId() != null) {
                        ps.setLong(2, model.getConnectionId());
                    } else {
                        ps.setNull(2, Types.INTEGER);
                    }
                    ps.setString(3, model.getSchemaName() == null ? "" : model.getSchemaName());
                    ps.setString(4, json);
                    ps.setString(5, model.getUpdatedAt().toString());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            model.setId(keys.getLong(1));
                        }
                    }
                }
            } else {
                String sql = "UPDATE schema_diagrams SET name = ?, layout_json = ?, updated_at = ? WHERE id = ?";
                try (Connection conn = database.openConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, model.getName() == null ? "ER Diagram" : model.getName());
                    ps.setString(2, json);
                    ps.setString(3, model.getUpdatedAt().toString());
                    ps.setLong(4, model.getId());
                    ps.executeUpdate();
                }
            }
            return model;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to save ER diagram layout", e);
        }
    }
}
