package com.dataforge.studio.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Full structural metadata for a database table or view.
 */
public class TableMetadata {
    private String catalog;
    private String schema;
    private String name;
    private String tableType = "TABLE";
    private String remarks;
    private final List<ColumnMetadata> columns = new ArrayList<>();
    private final List<IndexMetadata> indexes = new ArrayList<>();
    private final List<ForeignKeyMetadata> foreignKeys = new ArrayList<>();
    private final List<ConstraintMetadata> constraints = new ArrayList<>();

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

    public String getTableType() {
        return tableType;
    }

    public void setTableType(String tableType) {
        this.tableType = tableType;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public List<ColumnMetadata> getColumns() {
        return columns;
    }

    public List<IndexMetadata> getIndexes() {
        return indexes;
    }

    public List<ForeignKeyMetadata> getForeignKeys() {
        return foreignKeys;
    }

    public List<ConstraintMetadata> getConstraints() {
        return constraints;
    }

    public List<String> getPrimaryKeyColumns() {
        List<String> pks = new ArrayList<>();
        for (ColumnMetadata col : columns) {
            if (col.isPrimaryKey()) {
                pks.add(col.getName());
            }
        }
        return pks;
    }
}
