package com.dataforge.studio.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;

/**
 * Records export, migration, and favorite item metadata in SQLite.
 */
public class AuditHistoryRepository {

    private final MetadataDatabase database;

    public AuditHistoryRepository(MetadataDatabase database) {
        this.database = database;
    }

    public void recordExport(Long connectionId, String format, String sourceObject, String targetPath,
                             long rowCount, String status) {
        String sql = """
                INSERT INTO export_history(connection_id, format, source_object, target_path, row_count, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (connectionId != null) {
                ps.setLong(1, connectionId);
            } else {
                ps.setNull(1, Types.INTEGER);
            }
            ps.setString(2, format);
            ps.setString(3, sourceObject);
            ps.setString(4, targetPath);
            ps.setLong(5, rowCount);
            ps.setString(6, status);
            ps.setString(7, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record export history", e);
        }
    }

    public void recordMigration(String sourceLabel, String targetLabel, String migrationSql,
                                boolean applied, String status) {
        String sql = """
                INSERT INTO migration_history(source_label, target_label, migration_sql, applied, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, sourceLabel);
            ps.setString(2, targetLabel);
            ps.setString(3, migrationSql);
            ps.setInt(4, applied ? 1 : 0);
            ps.setString(5, status);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record migration history", e);
        }
    }

    public void addFavorite(String itemType, String itemKey, Long connectionId, String label) {
        String sql = """
                INSERT OR REPLACE INTO favorites(item_type, item_key, connection_id, label, created_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (Connection conn = database.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, itemType);
            ps.setString(2, itemKey);
            if (connectionId != null) {
                ps.setLong(3, connectionId);
            } else {
                ps.setNull(3, Types.INTEGER);
            }
            ps.setString(4, label);
            ps.setString(5, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save favorite item", e);
        }
    }
}
