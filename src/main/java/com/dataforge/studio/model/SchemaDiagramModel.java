package com.dataforge.studio.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Persisted ER diagram layout including node coordinates and manual relationships.
 */
public class SchemaDiagramModel {

    public static class EntityLayout {
        private String schema;
        private String tableName;
        private double x;
        private double y;

        public EntityLayout() {
        }

        public EntityLayout(String schema, String tableName, double x, double y) {
            this.schema = schema;
            this.tableName = tableName;
            this.x = x;
            this.y = y;
        }

        public String getSchema() {
            return schema;
        }

        public void setSchema(String schema) {
            this.schema = schema;
        }

        public String getTableName() {
            return tableName;
        }

        public void setTableName(String tableName) {
            this.tableName = tableName;
        }

        public double getX() {
            return x;
        }

        public void setX(double x) {
            this.x = x;
        }

        public double getY() {
            return y;
        }

        public void setY(double y) {
            this.y = y;
        }
    }

    private long id;
    private String name;
    private Long connectionId;
    private String schemaName;
    private final List<EntityLayout> entities = new ArrayList<>();
    private final List<ForeignKeyMetadata> manualRelationships = new ArrayList<>();
    private Instant updatedAt = Instant.now();

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public void setConnectionId(Long connectionId) {
        this.connectionId = connectionId;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public void setSchemaName(String schemaName) {
        this.schemaName = schemaName;
    }

    public List<EntityLayout> getEntities() {
        return entities;
    }

    public List<ForeignKeyMetadata> getManualRelationships() {
        return manualRelationships;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
