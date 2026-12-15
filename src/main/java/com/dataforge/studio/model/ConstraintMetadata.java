package com.dataforge.studio.model;

/**
 * Table-level constraint definition (CHECK, UNIQUE, PRIMARY KEY).
 */
public class ConstraintMetadata {
    public enum Kind {
        PRIMARY_KEY,
        UNIQUE,
        CHECK,
        FOREIGN_KEY
    }

    private String name;
    private Kind kind;
    private String expression;

    public ConstraintMetadata() {
    }

    public ConstraintMetadata(String name, Kind kind, String expression) {
        this.name = name;
        this.kind = kind;
        this.expression = expression;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }

    public String getExpression() {
        return expression;
    }

    public void setExpression(String expression) {
        this.expression = expression;
    }
}
