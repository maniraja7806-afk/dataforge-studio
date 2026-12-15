package com.dataforge.studio;

import com.dataforge.studio.model.AppSettings.SqlFormattingStyle;
import com.dataforge.studio.query.formatter.SqlFormatter;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SqlParserAndFormatterTest {

    private final SqlAnalysisService analysis = new SqlAnalysisService();
    private final SqlFormatter formatter = new SqlFormatter();

    @Test
    void splitsMultiStatementScriptRespectingStringsAndComments() {
        String script = """
                -- First statement; ignore semicolon in comment
                CREATE TABLE items (id INTEGER PRIMARY KEY, note TEXT);
                INSERT INTO items (id, note) VALUES (1, 'hello; world');
                SELECT * FROM items;
                """;
        List<String> stmts = analysis.splitStatements(script);
        assertEquals(3, stmts.size());
        assertTrue(stmts.get(1).contains("'hello; world'"));
    }

    @Test
    void detectsQueryTypesAndDestructiveOperations() {
        var select = analysis.inspect("SELECT u.id, o.total FROM users u JOIN orders o ON o.user_id = u.id");
        assertEquals("SELECT", select.queryType());
        assertFalse(select.destructive());
        assertTrue(select.referencedTables().contains("users"));
        assertTrue(select.referencedTables().contains("orders"));

        var drop = analysis.inspect("DROP TABLE users;");
        assertEquals("DROP", drop.queryType());
        assertTrue(drop.destructive());

        var deleteAll = analysis.inspect("DELETE FROM users;");
        assertEquals("DELETE", deleteAll.queryType());
        assertTrue(deleteAll.destructive());

        var deleteWhere = analysis.inspect("DELETE FROM users WHERE id = 5;");
        assertEquals("DELETE", deleteWhere.queryType());
        assertFalse(deleteWhere.destructive());
    }

    @Test
    void formatsSqlInConfiguredStyles() {
        String raw = "select id, name from users where active = 1 and role = 'select from' order by name";
        String upper = formatter.format(raw, SqlFormattingStyle.STANDARD_UPPER, 4);
        assertTrue(upper.contains("SELECT\n    id,"));
        assertTrue(upper.contains("\nFROM users"));
        assertTrue(upper.contains("\nWHERE active = 1"));
        assertTrue(upper.contains("'select from'"));

        String lower = formatter.format(raw, SqlFormattingStyle.STANDARD_LOWER, 2);
        assertTrue(lower.startsWith("select"));
        assertTrue(lower.contains("\nfrom users"));
    }
}
