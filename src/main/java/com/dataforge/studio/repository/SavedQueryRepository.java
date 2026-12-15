package com.dataforge.studio.repository;

import com.dataforge.studio.model.SavedQuery;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Persistence for user-saved SQL queries.
 */
public class SavedQueryRepository {

    private final MetadataDatabase database;

    public SavedQueryRepository(MetadataDatabase database) {
        this.database = database;
    }

    public List<SavedQuery> findAll() {
        List<SavedQuery> items = new ArrayList<>();
        String sql = "SELECT * FROM saved_queries ORDER BY favorite DESC, folder, name";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                items.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load saved queries", e);
        }
        return items;
    }

    public SavedQuery save(SavedQuery query) {
        Instant now = Instant.now();
        query.setUpdatedAt(now);
        if (query.getCreatedAt() == null) {
            query.setCreatedAt(now);
        }
        if (query.getId() <= 0) {
            String sql = """
                    INSERT INTO saved_queries(name, folder, connection_id, sql_text, description, favorite, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, query.getName());
                ps.setString(2, query.getFolder() == null ? "General" : query.getFolder());
                if (query.getConnectionId() != null) {
                    ps.setLong(3, query.getConnectionId());
                } else {
                    ps.setNull(3, Types.INTEGER);
                }
                ps.setString(4, query.getSqlText() == null ? "" : query.getSqlText());
                ps.setString(5, query.getDescription() == null ? "" : query.getDescription());
                ps.setInt(6, query.isFavorite() ? 1 : 0);
                ps.setString(7, query.getCreatedAt().toString());
                ps.setString(8, query.getUpdatedAt().toString());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        query.setId(keys.getLong(1));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to save query", e);
            }
        } else {
            String sql = """
                    UPDATE saved_queries SET name = ?, folder = ?, connection_id = ?, sql_text = ?,
                        description = ?, favorite = ?, updated_at = ?
                    WHERE id = ?
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, query.getName());
                ps.setString(2, query.getFolder() == null ? "General" : query.getFolder());
                if (query.getConnectionId() != null) {
                    ps.setLong(3, query.getConnectionId());
                } else {
                    ps.setNull(3, Types.INTEGER);
                }
                ps.setString(4, query.getSqlText() == null ? "" : query.getSqlText());
                ps.setString(5, query.getDescription() == null ? "" : query.getDescription());
                ps.setInt(6, query.isFavorite() ? 1 : 0);
                ps.setString(7, query.getUpdatedAt().toString());
                ps.setLong(8, query.getId());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to update saved query", e);
            }
        }
        return query;
    }

    public void delete(long id) {
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM saved_queries WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete saved query", e);
        }
    }

    private SavedQuery mapRow(ResultSet rs) throws SQLException {
        SavedQuery q = new SavedQuery();
        q.setId(rs.getLong("id"));
        q.setName(rs.getString("name"));
        q.setFolder(rs.getString("folder"));
        long cid = rs.getLong("connection_id");
        q.setConnectionId(rs.wasNull() ? null : cid);
        q.setSqlText(rs.getString("sql_text"));
        q.setDescription(rs.getString("description"));
        q.setFavorite(rs.getInt("favorite") == 1);
        q.setCreatedAt(Instant.parse(rs.getString("created_at")));
        q.setUpdatedAt(Instant.parse(rs.getString("updated_at")));
        return q;
    }
}
