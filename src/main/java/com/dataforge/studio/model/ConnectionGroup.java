package com.dataforge.studio.model;

/**
 * Logical grouping for saved database connections.
 */
public class ConnectionGroup {
    private long id;
    private String name;
    private String colorHex;
    private int sortOrder;

    public ConnectionGroup() {
    }

    public ConnectionGroup(long id, String name, String colorHex, int sortOrder) {
        this.id = id;
        this.name = name;
        this.colorHex = colorHex;
        this.sortOrder = sortOrder;
    }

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

    public String getColorHex() {
        return colorHex;
    }

    public void setColorHex(String colorHex) {
        this.colorHex = colorHex;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    @Override
    public String toString() {
        return name == null ? "" : name;
    }
}
