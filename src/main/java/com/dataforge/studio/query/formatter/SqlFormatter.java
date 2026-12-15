package com.dataforge.studio.query.formatter;

import com.dataforge.studio.model.AppSettings.SqlFormattingStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Token-aware SQL formatter supporting configurable keyword casing, indentation,
 * and compact vs multi-line formatting while preserving string literals and comments.
 */
public class SqlFormatter {

    private static final Set<String> KEYWORDS = Set.of(
            "SELECT", "FROM", "WHERE", "AND", "OR", "NOT", "IN", "IS", "NULL",
            "JOIN", "INNER", "LEFT", "RIGHT", "FULL", "OUTER", "CROSS", "ON",
            "GROUP", "BY", "HAVING", "ORDER", "ASC", "DESC", "LIMIT", "OFFSET",
            "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE",
            "ALTER", "DROP", "ADD", "COLUMN", "PRIMARY", "KEY", "FOREIGN", "REFERENCES",
            "UNIQUE", "CHECK", "DEFAULT", "CONSTRAINT", "INDEX", "VIEW", "AS",
            "DISTINCT", "UNION", "ALL", "CASE", "WHEN", "THEN", "ELSE", "END",
            "WITH", "EXISTS", "BETWEEN", "LIKE", "ILIKE", "BEGIN", "COMMIT", "ROLLBACK",
            "IF", "REPLACE", "CASCADE", "RESTRICT", "AUTOINCREMENT", "AUTO_INCREMENT",
            "PRAGMA", "EXPLAIN", "RETURNING", "COUNT", "SUM", "AVG", "MIN", "MAX"
    );

    private static final Set<String> CLAUSE_BREAKS = Set.of(
            "SELECT", "FROM", "WHERE", "GROUP", "HAVING", "ORDER", "LIMIT",
            "OFFSET", "VALUES", "SET", "UNION", "RETURNING"
    );

    private static final Set<String> JOIN_PREFIXES = Set.of(
            "INNER", "LEFT", "RIGHT", "FULL", "CROSS", "JOIN"
    );

    public String format(String sql, SqlFormattingStyle style, int tabSize) {
        if (sql == null || sql.isBlank()) {
            return "";
        }
        List<Token> tokens = tokenize(sql);
        if (style == SqlFormattingStyle.COMPACT) {
            return formatCompact(tokens, style);
        }
        String indent = " ".repeat(Math.max(2, tabSize));
        StringBuilder out = new StringBuilder();
        int parenDepth = 0;
        boolean newLinePending = false;
        boolean inSelectList = false;

        for (int i = 0; i < tokens.size(); i++) {
            Token tok = tokens.get(i);
            Token prev = i > 0 ? tokens.get(i - 1) : null;
            Token next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;

            if (tok.type == TokenType.COMMENT) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append(' ');
                }
                out.append(tok.text).append('\n');
                newLinePending = true;
                continue;
            }

            String upper = tok.type == TokenType.WORD ? tok.text.toUpperCase(Locale.ROOT) : tok.text;

            if (tok.type == TokenType.WORD && KEYWORDS.contains(upper)) {
                String cased = style == SqlFormattingStyle.STANDARD_LOWER
                        ? upper.toLowerCase(Locale.ROOT)
                        : upper;

                if (parenDepth == 0 && CLAUSE_BREAKS.contains(upper)) {
                    if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                        out.append('\n');
                    }
                    out.append(cased);
                    inSelectList = upper.equals("SELECT");
                    if (upper.equals("SELECT")) {
                        out.append('\n').append(indent);
                        newLinePending = true;
                    } else {
                        newLinePending = false;
                    }
                    continue;
                }

                if (parenDepth == 0 && JOIN_PREFIXES.contains(upper)) {
                    boolean isContinuationOfJoin = prev != null && prev.type == TokenType.WORD
                            && JOIN_PREFIXES.contains(prev.text.toUpperCase(Locale.ROOT));
                    if (!isContinuationOfJoin) {
                        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                            out.append('\n');
                        }
                    } else {
                        out.append(' ');
                    }
                    out.append(cased);
                    newLinePending = false;
                    inSelectList = false;
                    continue;
                }

                if (parenDepth == 0 && (upper.equals("AND") || upper.equals("OR")) && !inSelectList) {
                    out.append('\n').append(indent).append(cased);
                    newLinePending = false;
                    continue;
                }

                appendWithSpace(out, prev, cased, newLinePending);
                newLinePending = false;
                continue;
            }

            if (tok.text.equals(",")) {
                out.append(',');
                if (inSelectList && parenDepth == 0) {
                    out.append('\n').append(indent);
                    newLinePending = true;
                } else if (parenDepth == 1 && next != null && !next.text.equals(")")) {
                    out.append('\n').append(indent);
                    newLinePending = true;
                } else {
                    out.append(' ');
                    newLinePending = true;
                }
                continue;
            }

            if (tok.text.equals("(")) {
                if (prev != null && prev.type == TokenType.WORD && !KEYWORDS.contains(prev.text.toUpperCase(Locale.ROOT))) {
                    out.append('(');
                } else if (out.length() > 0 && !endsWithSpaceOrNewline(out)) {
                    out.append('(');
                } else {
                    out.append('(');
                }
                parenDepth++;
                newLinePending = true;
                continue;
            }

            if (tok.text.equals(")")) {
                parenDepth = Math.max(0, parenDepth - 1);
                out.append(')');
                newLinePending = false;
                continue;
            }

            if (tok.text.equals(";")) {
                out.append(";\n");
                inSelectList = false;
                newLinePending = true;
                continue;
            }

            if (tok.text.equals(".")) {
                out.append('.');
                newLinePending = true;
                continue;
            }

            appendWithSpace(out, prev, tok.text, newLinePending);
            newLinePending = false;
        }

        return out.toString().trim();
    }

    private String formatCompact(List<Token> tokens, SqlFormattingStyle style) {
        StringBuilder out = new StringBuilder();
        Token prev = null;
        for (Token tok : tokens) {
            if (tok.type == TokenType.COMMENT) {
                continue;
            }
            String val = tok.text;
            if (tok.type == TokenType.WORD && KEYWORDS.contains(val.toUpperCase(Locale.ROOT))) {
                val = val.toUpperCase(Locale.ROOT);
            }
            if (val.equals(",") || val.equals(";") || val.equals(")") || val.equals(".")) {
                out.append(val);
            } else if (prev != null && (prev.text.equals("(") || prev.text.equals("."))) {
                out.append(val);
            } else {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(val);
            }
            prev = tok;
        }
        return out.toString().trim();
    }

    private void appendWithSpace(StringBuilder out, Token prev, String text, boolean suppressSpace) {
        if (!suppressSpace && out.length() > 0 && !endsWithSpaceOrNewline(out)
                && (prev == null || (!prev.text.equals("(") && !prev.text.equals(".")))) {
            out.append(' ');
        }
        out.append(text);
    }

    private boolean endsWithSpaceOrNewline(StringBuilder out) {
        if (out.length() == 0) return true;
        char c = out.charAt(out.length() - 1);
        return c == ' ' || c == '\n' || c == '\t';
    }

    private enum TokenType {
        WORD, STRING, NUMBER, SYMBOL, COMMENT
    }

    private record Token(TokenType type, String text) {
    }

    private List<Token> tokenize(String sql) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                int end = sql.indexOf('\n', i);
                if (end < 0) end = n;
                tokens.add(new Token(TokenType.COMMENT, sql.substring(i, end).trim()));
                i = end;
                continue;
            }
            if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                tokens.add(new Token(TokenType.COMMENT, sql.substring(i, end)));
                i = end;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                char quote = c;
                int start = i++;
                while (i < n) {
                    if (sql.charAt(i) == quote) {
                        if (i + 1 < n && sql.charAt(i + 1) == quote) {
                            i += 2;
                        } else {
                            i++;
                            break;
                        }
                    } else {
                        i++;
                    }
                }
                tokens.add(new Token(TokenType.STRING, sql.substring(start, i)));
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i++;
                while (i < n && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '_')) {
                    i++;
                }
                tokens.add(new Token(TokenType.WORD, sql.substring(start, i)));
                continue;
            }
            if (Character.isDigit(c)) {
                int start = i++;
                while (i < n && (Character.isDigit(sql.charAt(i)) || sql.charAt(i) == '.')) {
                    i++;
                }
                tokens.add(new Token(TokenType.NUMBER, sql.substring(start, i)));
                continue;
            }
            if (i + 1 < n) {
                String two = sql.substring(i, i + 2);
                if (two.equals("<>") || two.equals("!=") || two.equals("<=") || two.equals(">=") || two.equals("||")) {
                    tokens.add(new Token(TokenType.SYMBOL, two));
                    i += 2;
                    continue;
                }
            }
            tokens.add(new Token(TokenType.SYMBOL, String.valueOf(c)));
            i++;
        }
        return tokens;
    }
}
