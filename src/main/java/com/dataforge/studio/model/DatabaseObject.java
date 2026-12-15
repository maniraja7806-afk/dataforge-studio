package com.dataforge.studio.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unified node representation for Database Explorer items and Inspector properties.
 */
public class DatabaseObject {
    private long connectionId;
    private String catalog;
    private String schema;
    private String name;
    private DatabaseObjectType type;
    private String remarks;
    private final Map<String, String> properties = new LinkedHashMap<>();

    public DatabaseObject() {
    }

    public DatabaseObject(long connectionId, String catalog, String schema, String name, DatabaseObjectType type) {
        this.connectionId = connectionId;
        this.catalog = catalog;
        this.schema = schema;
        this.name = name;
        this.type = type;
    }

    public long getConnectionId() {
        return connectionId;
    }

    public void setConnectionId(long connectionId) {
        this.connectionId = connectionId;
    }

    public String getCatalog() {
        return catalog;
    }

    public void setCatalog(String catalog) {
        this.catalog = catalog;
    }

    public String getSchema() {
        return schema;
    }

    public void setSchema(String schema) {
        this.schema = schema;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public DatabaseObjectType getType() {
        return type;
    }

    public void setType(DatabaseObjectType type) {
        this.type = type;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public Map<String, String> getProperties() {
        return properties;
    }

    public String getQualifiedName(DatabaseEngine engine) {
        if (name == null) {
            return "";
        }
        String quotedName = engine != null ? engine.quoteIdentifier(name) : name;
        if (schema != null && !schema.isBlank() && engine != null && engine.isSupportsSchemas()) {
            return engine.quoteIdentifier(schema) + "." + quotedName;
        }
        return quotedName;
    }

    @Override
    public String toString() {
        return name == null ? "" : name;
    }
}
