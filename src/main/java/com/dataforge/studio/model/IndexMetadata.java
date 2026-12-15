package com.dataforge.studio.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Index metadata for a database table.
 */
public class IndexMetadata {
    private String name;
    private String tableName;
    private boolean unique;
    private String type;
    private final List<String> columns = new ArrayList<>();

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTableName() {
        return tableName;
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public boolean isUnique() {
        return unique;
    }

    public void setUnique(boolean unique) {
        this.unique = unique;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public List<String> getColumns() {
        return columns;
    }
}
