package com.dataforge.studio.database.dialect;

import com.dataforge.studio.model.DatabaseEngine;

public class MariaDbDialect extends MySqlDialect {
    public MariaDbDialect() {
        super(DatabaseEngine.MARIADB);
    }
}
