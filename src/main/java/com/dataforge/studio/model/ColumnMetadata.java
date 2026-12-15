package com.dataforge.studio.model;

/**
 * Column metadata retrieved via JDBC DatabaseMetaData or dialect introspection.
 */
public class ColumnMetadata {
    private String name;
    private String dataType;
    private int jdbcType;
    private int columnSize;
    private int decimalDigits;
    private boolean nullable;
    private boolean primaryKey;
    private boolean autoIncrement;
    private boolean unique;
    private String defaultValue;
    private String remarks;
    private int ordinalPosition;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDataType() {
        return dataType;
    }

    public void setDataType(String dataType) {
        this.dataType = dataType;
    }

    public int getJdbcType() {
        return jdbcType;
    }

    public void setJdbcType(int jdbcType) {
        this.jdbcType = jdbcType;
    }

    public int getColumnSize() {
        return columnSize;
    }

    public void setColumnSize(int columnSize) {
        this.columnSize = columnSize;
    }

    public int getDecimalDigits() {
        return decimalDigits;
    }

    public void setDecimalDigits(int decimalDigits) {
        this.decimalDigits = decimalDigits;
    }

    public boolean isNullable() {
        return nullable;
    }

    public void setNullable(boolean nullable) {
        this.nullable = nullable;
    }

    public boolean isPrimaryKey() {
        return primaryKey;
    }

    public void setPrimaryKey(boolean primaryKey) {
        this.primaryKey = primaryKey;
    }

    public boolean isAutoIncrement() {
        return autoIncrement;
    }

    public void setAutoIncrement(boolean autoIncrement) {
        this.autoIncrement = autoIncrement;
    }

    public boolean isUnique() {
        return unique;
    }

    public void setUnique(boolean unique) {
        this.unique = unique;
    }

    public String getDefaultValue() {
        return defaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        this.defaultValue = defaultValue;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public int getOrdinalPosition() {
        return ordinalPosition;
    }

    public void setOrdinalPosition(int ordinalPosition) {
        this.ordinalPosition = ordinalPosition;
    }

    public String getFormattedType() {
        if (dataType == null) {
            return "";
        }
        String upper = dataType.toUpperCase();
        if (upper.contains("(") || upper.equals("INTEGER") || upper.equals("INT")
                || upper.equals("BIGINT") || upper.equals("TEXT") || upper.equals("BOOLEAN")
                || upper.equals("DATE") || upper.equals("TIMESTAMP") || upper.equals("BLOB")) {
            return dataType;
        }
        if (columnSize > 0 && (upper.contains("CHAR") || upper.contains("BINARY"))) {
            return dataType + "(" + columnSize + ")";
        }
        if (columnSize > 0 && (upper.contains("DECIMAL") || upper.contains("NUMERIC"))) {
            return dataType + "(" + columnSize + "," + decimalDigits + ")";
        }
        return dataType;
    }
}
