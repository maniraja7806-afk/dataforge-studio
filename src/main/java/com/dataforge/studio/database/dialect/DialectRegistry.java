package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.DatabaseEngine;

import java.util.EnumMap;
import java.util.Map;

/**
 * Resolves the appropriate {@link SqlDialect} for a given {@link DatabaseEngine}.
 */
public final class DialectRegistry {

    private static final Map<DatabaseEngine, SqlDialect> DIALECTS = new EnumMap<>(DatabaseEngine.class);

    static {
        DIALECTS.put(DatabaseEngine.SQLITE, new SqliteDialect());
        DIALECTS.put(DatabaseEngine.POSTGRESQL, new PostgreSqlDialect());
        DIALECTS.put(DatabaseEngine.MYSQL, new MySqlDialect());
        DIALECTS.put(DatabaseEngine.MARIADB, new MariaDbDialect());
        DIALECTS.put(DatabaseEngine.SQLSERVER, new SqlServerDialect());
    }

    private DialectRegistry() {
    }

    public static SqlDialect forEngine(DatabaseEngine engine) {
        if (engine == null) {
            return DIALECTS.get(DatabaseEngine.SQLITE);
        }
        return DIALECTS.getOrDefault(engine, DIALECTS.get(DatabaseEngine.SQLITE));
    }
}
