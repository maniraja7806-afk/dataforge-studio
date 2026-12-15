package com.dataforge.studio.query.parser;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.alter.Alter;
import net.sf.jsqlparser.statement.create.index.CreateIndex;
import net.sf.jsqlparser.statement.create.table.CreateTable;
import net.sf.jsqlparser.statement.create.view.CreateView;
import net.sf.jsqlparser.statement.delete.Delete;
import net.sf.jsqlparser.statement.drop.Drop;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.truncate.Truncate;
import net.sf.jsqlparser.statement.update.Update;
import net.sf.jsqlparser.util.TablesNamesFinder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Parses and inspects SQL queries using JSqlParser for statement splitting,
 * type detection, table extraction, and destructive-operation detection.
 */
public class SqlAnalysisService {

    public record SqlInspection(
            String queryType,
            boolean destructive,
            String destructiveReason,
            List<String> referencedTables,
            boolean validSyntax,
            String parseError
    ) {
    }

    public List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        if (script == null || script.isBlank()) {
            return statements;
        }
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;

        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            char next = i + 1 < script.length() ? script.charAt(i + 1) : '\0';

            if (inLineComment) {
                current.append(c);
                if (c == '\n') {
                    inLineComment = false;
                }
                continue;
            }
            if (inBlockComment) {
                current.append(c);
                if (c == '*' && next == '/') {
                    current.append(next);
                    i++;
                    inBlockComment = false;
                }
                continue;
            }
            if (inSingleQuote) {
                current.append(c);
                if (c == '\'' && next == '\'') {
                    current.append(next);
                    i++;
                } else if (c == '\'') {
                    inSingleQuote = false;
                }
                continue;
            }
            if (inDoubleQuote) {
                current.append(c);
                if (c == '"' && next == '"') {
                    current.append(next);
                    i++;
                } else if (c == '"') {
                    inDoubleQuote = false;
                }
                continue;
            }

            if (c == '-' && next == '-') {
                inLineComment = true;
                current.append(c);
            } else if (c == '/' && next == '*') {
                inBlockComment = true;
                current.append(c);
            } else if (c == '\'') {
                inSingleQuote = true;
                current.append(c);
            } else if (c == '"') {
                inDoubleQuote = true;
                current.append(c);
            } else if (c == ';') {
                String trimmed = current.toString().trim();
                if (!trimmed.isEmpty() && !isCommentOnly(trimmed)) {
                    statements.add(trimmed);
                }
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        String trailing = current.toString().trim();
        if (!trailing.isEmpty() && !isCommentOnly(trailing)) {
            statements.add(trailing);
        }
        return statements;
    }

    public SqlInspection inspect(String sql) {
        if (sql == null || sql.isBlank()) {
            return new SqlInspection("EMPTY", false, "", List.of(), true, null);
        }
        String stripped = stripLeadingComments(sql).trim();
        String upperPrefix = stripped.toUpperCase(Locale.ROOT);

        try {
            Statements parsed = CCJSqlParserUtil.parseStatements(sql);
            if (parsed != null && !parsed.isEmpty()) {
                Statement first = parsed.get(0);
                String type = classifyStatement(first);
                List<String> tableList = extractTablesSafely(first);

                boolean destructive = false;
                String reason = "";
                if (first instanceof Drop) {
                    destructive = true;
                    reason = "DROP statement permanently removes database objects.";
                } else if (first instanceof Truncate) {
                    destructive = true;
                    reason = "TRUNCATE deletes all rows from the table.";
                } else if (first instanceof Delete del && del.getWhere() == null) {
                    destructive = true;
                    reason = "DELETE without a WHERE clause will delete every row in the table.";
                } else if (first instanceof Update upd && upd.getWhere() == null) {
                    destructive = true;
                    reason = "UPDATE without a WHERE clause will modify every row in the table.";
                }
                return new SqlInspection(type, destructive, reason, tableList, true, null);
            }
        } catch (JSQLParserException e) {
            String fallbackType = detectFallbackType(upperPrefix);
            boolean destructive = fallbackType.equals("DROP") || fallbackType.equals("TRUNCATE");
            String reason = destructive ? fallbackType + " is a destructive operation." : "";
            return new SqlInspection(fallbackType, destructive, reason, List.of(), false, e.getMessage());
        }

        String fallbackType = detectFallbackType(upperPrefix);
        return new SqlInspection(fallbackType, false, "", List.of(), true, null);
    }

    private List<String> extractTablesSafely(Statement stmt) {
        try {
            TablesNamesFinder<Void> finder = new TablesNamesFinder<>();
            Set<String> tables = finder.getTables(stmt);
            return new ArrayList<>(tables);
        } catch (UnsupportedOperationException e) {
            if (stmt instanceof CreateIndex ci && ci.getTable() != null) {
                return List.of(ci.getTable().getName());
            }
            if (stmt instanceof CreateTable ct && ct.getTable() != null) {
                return List.of(ct.getTable().getName());
            }
            if (stmt instanceof Alter al && al.getTable() != null) {
                return List.of(al.getTable().getName());
            }
            if (stmt instanceof Drop dr && dr.getName() != null) {
                return List.of(dr.getName().getName());
            }
            return List.of();
        }
    }

    private String classifyStatement(Statement stmt) {
        if (stmt instanceof Select) return "SELECT";
        if (stmt instanceof Insert) return "INSERT";
        if (stmt instanceof Update) return "UPDATE";
        if (stmt instanceof Delete) return "DELETE";
        if (stmt instanceof CreateTable || stmt instanceof CreateView || stmt instanceof CreateIndex) return "CREATE";
        if (stmt instanceof Alter) return "ALTER";
        if (stmt instanceof Drop) return "DROP";
        if (stmt instanceof Truncate) return "TRUNCATE";
        return stmt.getClass().getSimpleName().toUpperCase(Locale.ROOT);
    }

    private String detectFallbackType(String upperPrefix) {
        if (upperPrefix.startsWith("SELECT") || upperPrefix.startsWith("WITH")) return "SELECT";
        if (upperPrefix.startsWith("INSERT")) return "INSERT";
        if (upperPrefix.startsWith("UPDATE")) return "UPDATE";
        if (upperPrefix.startsWith("DELETE")) return "DELETE";
        if (upperPrefix.startsWith("CREATE")) return "CREATE";
        if (upperPrefix.startsWith("ALTER")) return "ALTER";
        if (upperPrefix.startsWith("DROP")) return "DROP";
        if (upperPrefix.startsWith("TRUNCATE")) return "TRUNCATE";
        if (upperPrefix.startsWith("EXPLAIN")) return "EXPLAIN";
        if (upperPrefix.startsWith("PRAGMA")) return "PRAGMA";
        if (upperPrefix.startsWith("BEGIN")) return "BEGIN";
        if (upperPrefix.startsWith("COMMIT")) return "COMMIT";
        if (upperPrefix.startsWith("ROLLBACK")) return "ROLLBACK";
        return "OTHER";
    }

    private boolean isCommentOnly(String text) {
        for (String line : text.split("\\R")) {
            String t = line.trim();
            if (!t.isEmpty() && !t.startsWith("--")) {
                return false;
            }
        }
        return true;
    }

    private String stripLeadingComments(String sql) {
        String s = sql.trim();
        while (true) {
            if (s.startsWith("--")) {
                int nl = s.indexOf('\n');
                if (nl < 0) return "";
                s = s.substring(nl + 1).trim();
            } else if (s.startsWith("/*")) {
                int end = s.indexOf("*/");
                if (end < 0) return "";
                s = s.substring(end + 2).trim();
            } else {
                break;
            }
        }
        return s;
    }
}
