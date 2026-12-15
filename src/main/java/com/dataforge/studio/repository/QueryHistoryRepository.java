package com.dataforge.studio.repository;

import com.dataforge.studio.model.QueryHistoryEntry;
import com.dataforge.studio.security.CredentialMasker;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists and queries execution history entries with credential masking.
 */
public class QueryHistoryRepository {

    private final MetadataDatabase database;

    public QueryHistoryRepository(MetadataDatabase database) {
        this.database = database;
    }

    public QueryHistoryEntry record(QueryHistoryEntry entry) {
        if (entry.getExecutedAt() == null) {
            entry.setExecutedAt(Instant.now());
        }
        String sanitizedSql = CredentialMasker.maskSqlCredentials(entry.getSqlText());
        String sanitizedError = CredentialMasker.maskJdbcUrl(entry.getErrorMessage());

        String sql = """
                INSERT INTO query_history(
                    connection_id, connection_name, database_name, sql_text, query_type,
                    executed_at, duration_ms, rows_affected, success, error_message, favorite
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if (entry.getConnectionId() != null) {
                ps.setLong(1, entry.getConnectionId());
            } else {
                ps.setNull(1, Types.INTEGER);
            }
            ps.setString(2, entry.getConnectionName() == null ? "Unknown" : entry.getConnectionName());
            ps.setString(3, entry.getDatabaseName() == null ? "" : entry.getDatabaseName());
            ps.setString(4, sanitizedSql);
            ps.setString(5, entry.getQueryType() == null ? "OTHER" : entry.getQueryType());
            ps.setString(6, entry.getExecutedAt().toString());
            ps.setLong(7, entry.getDurationMs());
            ps.setLong(8, entry.getRowsAffected());
            ps.setInt(9, entry.isSuccess() ? 1 : 0);
            ps.setString(10, sanitizedError);
            ps.setInt(11, entry.isFavorite() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    entry.setId(keys.getLong(1));
                }
            }
            entry.setSqlText(sanitizedSql);
            entry.setErrorMessage(sanitizedError);
            return entry;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record query history", e);
        }
    }

    public List<QueryHistoryEntry> search(String filterText, int limit) {
        List<QueryHistoryEntry> entries = new ArrayList<>();
        boolean hasFilter = filterText != null && !filterText.isBlank();
        String sql = hasFilter
                ? "SELECT * FROM query_history WHERE sql_text LIKE ? OR connection_name LIKE ? ORDER BY executed_at DESC LIMIT ?"
                : "SELECT * FROM query_history ORDER BY executed_at DESC LIMIT ?";

        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (hasFilter) {
                String pattern = "%" + filterText.trim() + "%";
                ps.setString(1, pattern);
                ps.setString(2, pattern);
                ps.setInt(3, limit);
            } else {
                ps.setInt(1, limit);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to search query history", e);
        }
        return entries;
    }

    public void toggleFavorite(long id, boolean favorite) {
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE query_history SET favorite = ? WHERE id = ?")) {
            ps.setInt(1, favorite ? 1 : 0);
            ps.setLong(2, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update history favorite", e);
        }
    }

    public void delete(long id) {
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM query_history WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete history entry", e);
        }
    }

    public int purgeOlderThanDays(int days) {
        if (days <= 0) {
            return 0;
        }
        String cutoff = Instant.now().minus(days, ChronoUnit.DAYS).toString();
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM query_history WHERE favorite = 0 AND executed_at < ?")) {
            ps.setString(1, cutoff);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to purge query history", e);
        }
    }

    private QueryHistoryEntry mapRow(ResultSet rs) throws SQLException {
        QueryHistoryEntry e = new QueryHistoryEntry();
        e.setId(rs.getLong("id"));
        long cid = rs.getLong("connection_id");
        e.setConnectionId(rs.wasNull() ? null : cid);
        e.setConnectionName(rs.getString("connection_name"));
        e.setDatabaseName(rs.getString("database_name"));
        e.setSqlText(rs.getString("sql_text"));
        e.setQueryType(rs.getString("query_type"));
        e.setExecutedAt(Instant.parse(rs.getString("executed_at")));
        e.setDurationMs(rs.getLong("duration_ms"));
        e.setRowsAffected(rs.getLong("rows_affected"));
        e.setSuccess(rs.getInt("success") == 1);
        e.setErrorMessage(rs.getString("error_message"));
        e.setFavorite(rs.getInt("favorite") == 1);
        return e;
    }
}
