package com.dataforge.studio.repository;

import com.dataforge.studio.model.QuerySnippet;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Persistence for built-in and custom SQL snippets.
 */
public class SnippetRepository {

    private final MetadataDatabase database;

    public SnippetRepository(MetadataDatabase database) {
        this.database = database;
    }

    public List<QuerySnippet> findAll() {
        List<QuerySnippet> list = new ArrayList<>();
        String sql = "SELECT * FROM query_snippets ORDER BY category, name";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load query snippets", e);
        }
        return list;
    }

    public QuerySnippet save(QuerySnippet snippet) {
        if (snippet.getCreatedAt() == null) {
            snippet.setCreatedAt(Instant.now());
        }
        if (snippet.getId() <= 0) {
            String sql = """
                    INSERT INTO query_snippets(name, category, trigger_prefix, sql_template, description, built_in, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, snippet.getName());
                ps.setString(2, snippet.getCategory() == null ? "Custom" : snippet.getCategory());
                ps.setString(3, snippet.getTriggerPrefix() == null ? "" : snippet.getTriggerPrefix());
                ps.setString(4, snippet.getSqlTemplate() == null ? "" : snippet.getSqlTemplate());
                ps.setString(5, snippet.getDescription() == null ? "" : snippet.getDescription());
                ps.setInt(6, snippet.isBuiltIn() ? 1 : 0);
                ps.setString(7, snippet.getCreatedAt().toString());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        snippet.setId(keys.getLong(1));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to save snippet", e);
            }
        } else {
            String sql = """
                    UPDATE query_snippets SET name = ?, category = ?, trigger_prefix = ?,
                        sql_template = ?, description = ?
                    WHERE id = ?
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, snippet.getName());
                ps.setString(2, snippet.getCategory() == null ? "Custom" : snippet.getCategory());
                ps.setString(3, snippet.getTriggerPrefix() == null ? "" : snippet.getTriggerPrefix());
                ps.setString(4, snippet.getSqlTemplate() == null ? "" : snippet.getSqlTemplate());
                ps.setString(5, snippet.getDescription() == null ? "" : snippet.getDescription());
                ps.setLong(6, snippet.getId());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to update snippet", e);
            }
        }
        return snippet;
    }

    public void delete(long id) {
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM query_snippets WHERE id = ? AND built_in = 0")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete snippet", e);
        }
    }

    private QuerySnippet mapRow(ResultSet rs) throws SQLException {
        QuerySnippet s = new QuerySnippet();
        s.setId(rs.getLong("id"));
        s.setName(rs.getString("name"));
        s.setCategory(rs.getString("category"));
        s.setTriggerPrefix(rs.getString("trigger_prefix"));
        s.setSqlTemplate(rs.getString("sql_template"));
        s.setDescription(rs.getString("description"));
        s.setBuiltIn(rs.getInt("built_in") == 1);
        s.setCreatedAt(Instant.parse(rs.getString("created_at")));
        return s;
    }
}
