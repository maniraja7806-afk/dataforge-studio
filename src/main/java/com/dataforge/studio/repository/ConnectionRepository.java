package com.dataforge.studio.repository;

import com.dataforge.studio.model.ConnectionGroup;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Persistence operations for connection profiles and connection groups.
 */
public class ConnectionRepository {

    private final MetadataDatabase database;

    public ConnectionRepository(MetadataDatabase database) {
        this.database = database;
    }

    public List<ConnectionGroup> findAllGroups() {
        List<ConnectionGroup> groups = new ArrayList<>();
        String sql = "SELECT id, name, color_hex, sort_order FROM connection_groups ORDER BY sort_order, name";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                groups.add(new ConnectionGroup(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("color_hex"),
                        rs.getInt("sort_order")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load connection groups", e);
        }
        return groups;
    }

    public ConnectionGroup saveGroup(String name, String colorHex) {
        String sql = "INSERT INTO connection_groups(name, color_hex, sort_order) VALUES (?, ?, 99)";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, colorHex == null ? "#3B82F6" : colorHex);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                long id = keys.next() ? keys.getLong(1) : 0;
                return new ConnectionGroup(id, name, colorHex, 99);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create connection group: " + name, e);
        }
    }

    public List<ConnectionProfile> findAllConnections() {
        List<ConnectionProfile> list = new ArrayList<>();
        String sql = """
                SELECT c.*, COALESCE(g.name, 'Local') AS group_name
                FROM connections c
                LEFT JOIN connection_groups g ON c.group_id = g.id
                ORDER BY c.favorite DESC, COALESCE(g.sort_order, 999), c.name
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load connection profiles", e);
        }
        return list;
    }

    public Optional<ConnectionProfile> findById(long id) {
        String sql = """
                SELECT c.*, COALESCE(g.name, 'Local') AS group_name
                FROM connections c
                LEFT JOIN connection_groups g ON c.group_id = g.id
                WHERE c.id = ?
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load connection profile id=" + id, e);
        }
        return Optional.empty();
    }

    public ConnectionProfile save(ConnectionProfile profile) {
        Instant now = Instant.now();
        profile.setUpdatedAt(now);
        if (profile.getCreatedAt() == null) {
            profile.setCreatedAt(now);
        }
        if (profile.getId() <= 0) {
            String sql = """
                    INSERT INTO connections(
                        name, engine, host, port, database_name, username, encrypted_password,
                        custom_jdbc_url, use_custom_jdbc_url, ssl_enabled, ssl_mode,
                        connection_timeout_sec, group_id, favorite, color_tag,
                        created_at, updated_at, last_connected_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bindParameters(ps, profile);
                ps.setString(16, profile.getCreatedAt().toString());
                ps.setString(17, profile.getUpdatedAt().toString());
                ps.setString(18, profile.getLastConnectedAt() != null ? profile.getLastConnectedAt().toString() : null);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        profile.setId(keys.getLong(1));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to insert connection profile", e);
            }
        } else {
            String sql = """
                    UPDATE connections SET
                        name = ?, engine = ?, host = ?, port = ?, database_name = ?, username = ?,
                        encrypted_password = ?, custom_jdbc_url = ?, use_custom_jdbc_url = ?,
                        ssl_enabled = ?, ssl_mode = ?, connection_timeout_sec = ?,
                        group_id = ?, favorite = ?, color_tag = ?, updated_at = ?, last_connected_at = ?
                    WHERE id = ?
                    """;
            try (Connection conn = database.openConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                bindParameters(ps, profile);
                ps.setString(16, profile.getUpdatedAt().toString());
                ps.setString(17, profile.getLastConnectedAt() != null ? profile.getLastConnectedAt().toString() : null);
                ps.setLong(18, profile.getId());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to update connection profile", e);
            }
        }
        return profile;
    }

    public void updateLastConnected(long connectionId) {
        String sql = "UPDATE connections SET last_connected_at = ? WHERE id = ?";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, Instant.now().toString());
            ps.setLong(2, connectionId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update last_connected_at", e);
        }
    }

    public void delete(long connectionId) {
        String sql = "DELETE FROM connections WHERE id = ?";
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, connectionId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete connection profile", e);
        }
    }

    private void bindParameters(PreparedStatement ps, ConnectionProfile p) throws SQLException {
        ps.setString(1, p.getName());
        ps.setString(2, p.getEngine().name());
        ps.setString(3, nullToEmpty(p.getHost()));
        ps.setInt(4, p.getPort());
        ps.setString(5, nullToEmpty(p.getDatabaseName()));
        ps.setString(6, nullToEmpty(p.getUsername()));
        ps.setString(7, nullToEmpty(p.getEncryptedPassword()));
        ps.setString(8, nullToEmpty(p.getCustomJdbcUrl()));
        ps.setInt(9, p.isUseCustomJdbcUrl() ? 1 : 0);
        ps.setInt(10, p.isSslEnabled() ? 1 : 0);
        ps.setString(11, p.getSslMode() == null ? "prefer" : p.getSslMode());
        ps.setInt(12, p.getConnectionTimeoutSeconds() > 0 ? p.getConnectionTimeoutSeconds() : 15);
        if (p.getGroupId() != null && p.getGroupId() > 0) {
            ps.setLong(13, p.getGroupId());
        } else {
            ps.setNull(13, Types.INTEGER);
        }
        ps.setInt(14, p.isFavorite() ? 1 : 0);
        ps.setString(15, p.getColorTag() == null ? "#3B82F6" : p.getColorTag());
    }

    private ConnectionProfile mapRow(ResultSet rs) throws SQLException {
        ConnectionProfile p = new ConnectionProfile();
        p.setId(rs.getLong("id"));
        p.setName(rs.getString("name"));
        p.setEngine(DatabaseEngine.fromString(rs.getString("engine")));
        p.setHost(rs.getString("host"));
        p.setPort(rs.getInt("port"));
        p.setDatabaseName(rs.getString("database_name"));
        p.setUsername(rs.getString("username"));
        p.setEncryptedPassword(rs.getString("encrypted_password"));
        p.setCustomJdbcUrl(rs.getString("custom_jdbc_url"));
        p.setUseCustomJdbcUrl(rs.getInt("use_custom_jdbc_url") == 1);
        p.setSslEnabled(rs.getInt("ssl_enabled") == 1);
        p.setSslMode(rs.getString("ssl_mode"));
        p.setConnectionTimeoutSeconds(rs.getInt("connection_timeout_sec"));
        long gid = rs.getLong("group_id");
        p.setGroupId(rs.wasNull() ? null : gid);
        p.setGroupName(rs.getString("group_name"));
        p.setFavorite(rs.getInt("favorite") == 1);
        p.setColorTag(rs.getString("color_tag"));
        String created = rs.getString("created_at");
        if (created != null && !created.isBlank()) {
            p.setCreatedAt(Instant.parse(created));
        }
        String updated = rs.getString("updated_at");
        if (updated != null && !updated.isBlank()) {
            p.setUpdatedAt(Instant.parse(updated));
        }
        String lastConn = rs.getString("last_connected_at");
        if (lastConn != null && !lastConn.isBlank()) {
            p.setLastConnectedAt(Instant.parse(lastConn));
        }
        return p;
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
