# DataForge Studio

**DataForge Studio** is a local-first Windows desktop database management and SQL development environment built with Java 21, JavaFX 21, and JDBC. It lets developers connect to databases, inspect schemas, author and format SQL, edit records, design tables, visualize ER diagrams, compare schemas, and run backups completely locally without AI services, cloud subscriptions, or mandatory online accounts.

---

## Table of Contents

1. [Features](#features)
2. [Screenshots](#screenshots)
3. [Technology Stack](#technology-stack)
4. [Supported Database Engines](#supported-database-engines)
5. [Installation Instructions](#installation-instructions)
6. [Development Setup & Maven Commands](#development-setup--maven-commands)
7. [Connection Setup Guide](#connection-setup-guide)
8. [SQL Editor Guide](#sql-editor-guide)
9. [Import & Export Guide](#import--export-guide)
10. [Schema Comparison & Migration Guide](#schema-comparison--migration-guide)
11. [Security Considerations](#security-considerations)
12. [Project Architecture](#project-architecture)
13. [Testing](#testing)
14. [Windows Packaging](#windows-packaging)
15. [Known Limitations](#known-limitations)
16. [Future Roadmap](#future-roadmap)
17. [License](#license)

---

## Features

- **Connection Manager**: Create, edit, duplicate, rename, group, favorite, search, test, connect, disconnect, and reconnect database profiles. Export and import connection profiles without credentials.
- **Multi-Engine JDBC Support**: Real JDBC connectivity for **SQLite**, **PostgreSQL**, **MySQL**, **MariaDB**, and **Microsoft SQL Server** using HikariCP connection pooling and engine-specific SQL dialects.
- **Windows DPAPI Security**: Encrypts stored database passwords using native Windows `CryptProtectData` / `CryptUnprotectData` via JNA, masks credentials in logs and query history, and guards destructive SQL.
- **Dynamic Database Explorer**: Browse databases, schemas, tables, views, indexes, functions, stored procedures, triggers, and sequences with context-menu DDL generation, table rename/drop confirmations, and direct exports.
- **Multi-Tab SQL Editor**: RichTextFX editor with SQL syntax highlighting, line numbers, active-line highlighting, bracket matching, auto-indent, find/replace, configurable SQL formatting, metadata-driven autocomplete, saved queries, and snippets.
- **Query Execution & Result Grid**: Background execution, query timeout, cancellation (`Statement.cancel()`), multiple result sets, column sorting, filtering, pagination, `<NULL>` visualization, clipboard copy, and confirmed inline transactional cell editing.
- **Table Designer & Data Manager**: Visual table creation and column editing with live engine-specific DDL preview, plus a full record browser for inserting, editing, duplicating, and deleting rows via `PreparedStatement`.
- **ER Diagram Designer**: Auto-generated entity relationship diagrams from real JDBC foreign-key metadata, draggable entity cards, zoom and pan, manual relationships, persisted layouts in SQLite, and PNG/SVG export.
- **Import & Export Studio**: Preview-first CSV, JSON, and SQL script importing with column mapping, delimiter/encoding/null-marker configuration, batching, transactions, and error reports; streaming CSV, JSON, SQL `INSERT`, and schema DDL exporting.
- **Schema Comparison & Migration**: Compare two live connections or schemas across tables, columns, primary keys, foreign keys, indexes, and views, and generate reviewable migration SQL without auto-applying changes.
- **Transaction Manager & Query Analysis**: Explicit `Begin`, `Commit`, `Rollback`, and `Auto-Commit` controls with uncommitted-change warnings, plus measured execution metrics and database-provided `EXPLAIN` plans.
- **Backup & Restore**: SQLite online `VACUUM INTO` backup and header verification, `pg_dump` / `pg_restore`, `mysqldump` / `mysql`, and SQL Server `BACKUP DATABASE` / `RESTORE DATABASE` workflows.

---

## Screenshots

> Screenshots are intentionally omitted rather than fabricated. Launch the application locally via `mvn javafx:run` or the Windows installer to explore the Graphite Dark interface.

---

## Technology Stack

| Layer | Technologies |
| --- | --- |
| Language & Runtime | Java 21 LTS |
| Desktop UI | JavaFX 21, FXML, JavaFX CSS, RichTextFX 0.11.3 |
| Build & Packaging | Apache Maven 3.9+, `jpackage`, WiX Toolset 3.14 |
| Database & SQL | JDBC, HikariCP 6.2.1, JSqlParser 5.0, SQLite (`sqlite-jdbc` 3.47.1.0) |
| Security | Windows DPAPI via JNA Platform 5.15.0 |
| Data & Serialization | Jackson 2.18.2, Apache Commons CSV 1.12.0 |
| Logging & Testing | SLF4J 2.0.16, Logback 1.5.12, JUnit 5.11.3 |

---

## Supported Database Engines

| Engine | JDBC Driver | Default Port | Schemas | Sequences | Backup / Restore |
| --- | --- | --- | --- | --- | --- |
| **SQLite** | `org.sqlite:sqlite-jdbc` | File / `:memory:` | Single (`main`) | No | Built-in `VACUUM INTO` & copy verification |
| **PostgreSQL** | `org.postgresql:postgresql` | `5432` | Yes | Yes | `pg_dump` / `pg_restore` |
| **MySQL** | `com.mysql:mysql-connector-j` | `3306` | Catalog-based | No | `mysqldump` / `mysql` |
| **MariaDB** | `org.mariadb.jdbc:mariadb-java-client` | `3306` | Catalog-based | No | `mysqldump` / `mysql` |
| **Microsoft SQL Server** | `com.microsoft.sqlserver:mssql-jdbc` | `1433` | Yes | Yes | `BACKUP DATABASE` / `RESTORE DATABASE` |

---

## Installation Instructions

### Windows Installer

Run `DataForge Studio-1.0.0.exe` built via `jpackage`. It bundles the Java 21 runtime and all required JDBC drivers, so users do not need to install Java or Maven separately.

### Running from Source

Prerequisites: **Java 21+** and **Apache Maven 3.9+**.

```powershell
git clone https://github.com/maniraja7806-afk/dataforge-studio.git
cd dataforge-studio
mvn clean test
mvn javafx:run
```

---

## Development Setup & Maven Commands

| Command | Description |
| --- | --- |
| `mvn clean compile` | Compile all application sources |
| `mvn test` | Run the full JUnit 5 test suite |
| `mvn javafx:run` | Launch DataForge Studio in development mode |
| `mvn clean package -DskipTests` | Build JAR and copy runtime dependencies to `target/jpackage-input/libs` |
| `.\scripts\build-windows-installer.ps1` | Build standalone Windows `.exe` installer in `dist/` |

---

## Connection Setup Guide

1. Click **+ Connection** in the toolbar (or **Database -> New Connection...**).
2. Select a **Database Engine** (`SQLite`, `PostgreSQL`, `MySQL`, `MariaDB`, or `Microsoft SQL Server`).
3. Provide host, port, database name (or SQLite `.db` file path / `:memory:`), username, password, SSL options, and timeout, or enable **Use custom JDBC URL**.
4. Click **Test Connection** to verify live connectivity, latency, and database version.
5. Click **Save** and double-click the connection in the **Databases** sidebar to connect and browse objects.

Detailed walkthrough: [docs/USER_GUIDE.md](docs/USER_GUIDE.md)

---

## SQL Editor Guide

- **Run Queries**: `Ctrl + Enter` or `F5` executes the selected SQL or statement at the caret; `Ctrl + Shift + Enter` executes the entire script.
- **Autocomplete**: `Ctrl + Space` (or auto-popup after 2+ characters / `table.`) completes SQL keywords, functions, tables, and columns from active connection metadata.
- **Formatting & Comments**: `Ctrl + Shift + F` formats SQL (`Keywords Uppercase`, `Keywords Lowercase`, or `Compact`); `Ctrl + /` toggles `--` line comments.
- **Find & Replace**: `Ctrl + F` / `Ctrl + H` opens the inline editor search/replace bar.
- **Query Analysis**: Click **Explain** to inspect the database-provided query plan alongside measured execution duration.

Full reference & shortcuts: [docs/SQL_EDITOR.md](docs/SQL_EDITOR.md)

---

## Import & Export Guide

- **Exporting**: Export any query result grid or database table to **CSV**, **JSON**, **SQL INSERT** statements, or schema DDL. Table exports stream rows directly from JDBC rather than buffering entire tables in memory.
- **Importing**: Open **Import** (**File -> Import Data...**), choose CSV, JSON, or a `.sql` script, configure delimiter, encoding, header detection, null marker, batch size, and transaction wrapping, **Preview File**, map columns, and confirm execution.

---

## Schema Comparison & Migration Guide

1. Open **Schema Diff** from the toolbar (**Tools -> Schema Comparison & Migration...**).
2. Select **Source** and **Target** active connections and optional schemas.
3. Click **Compare Schemas** to inspect table, column, primary key, foreign key, index, and view differences.
4. Review and edit the generated migration SQL in the lower pane. Migration scripts are never auto-applied and require explicit confirmation before execution.

---

## Security Considerations

- **Windows DPAPI Encryption**: Passwords are encrypted with `CryptProtectData` / `CryptUnprotectData` via JNA and stored only as `DPAPI:`-prefixed blobs in local SQLite (`dataforge-metadata.db`).
- **No Credential Leakage**: Passwords are excluded from JSON profile exports (`@JsonIgnore`) and redacted by `CredentialMasker` from logs, JDBC error messages, and `query_history`.
- **Parameterized Data Operations**: Table inserts, updates, deletes, and CSV/JSON batch imports use JDBC `PreparedStatement`.
- **Confirmation Prompts**: `DROP`, `TRUNCATE`, unfiltered `DELETE`/`UPDATE`, schema migration execution, database restores, and closing/disconnecting with uncommitted transactions require explicit user confirmation.

Full security design: [docs/SECURITY.md](docs/SECURITY.md)

---

## Project Architecture

```text
src/main/java/com/dataforge/studio/
├── app/                   # DataForgeLauncher & JavaFX Application bootstrap
├── backup/                # Engine-specific backup/restore service & UI pane
├── controller/            # MainWindowController, ConnectionDialog, SettingsDialog
├── database/
│   ├── connection/        # ConnectionManager, HikariCP + ActiveConnectionSession
│   ├── dialect/           # SqlDialect implementations for 5 engines
│   └── metadata/          # JDBC DatabaseMetaData & system catalog inspector
├── diagram/               # Interactive ER Diagram designer + PNG/SVG export
├── editor/                # RichTextFX SQL editor tab, highlighting & autocomplete
├── export/                # Streaming CSV, JSON, SQL INSERT, and DDL exporter
├── importer/              # Preview-first batched CSV/JSON/SQL import wizard
├── migration/             # Schema comparison engine & migration SQL review UI
├── model/                 # Domain & metadata models
├── query/
│   ├── execution/         # QueryExecutionService, timeouts, EXPLAIN, history
│   ├── formatter/         # Token-aware SQL formatter
│   └── parser/            # JSqlParser statement splitter & inspection
├── repository/            # SQLite MetadataDatabase & DAO repositories
├── results/               # Interactive ResultGridPane with pagination & edits
├── security/              # Windows DPAPI CredentialVault & CredentialMasker
├── service/               # DataForgeContext service container
├── table/                 # TableDataPane & visual TableDesignerPane
└── util/                  # AppPaths & crisp SVG icon helpers
```

More details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/DATABASE_SUPPORT.md](docs/DATABASE_SUPPORT.md).

---

## Testing

The JUnit 5 suite (`src/test/java/com/dataforge/studio/`) covers:
- `MetadataDatabaseTest`: SQLite metadata schema initialization, migrations, defaults, saved queries, settings, and credential-masked history.
- `ConnectionAndSecurityTest`: Windows DPAPI encryption/decryption, profile validation, connect/disconnect lifecycle, URL masking, and credential-free JSON export.
- `DialectAndEngineTest`: JDBC URL construction, SSL options, pagination SQL, and DDL generation across all 5 supported engines.
- `SqlParserAndFormatterTest`: Multi-statement splitting, JSqlParser inspection, destructive SQL detection, and formatting styles.
- `QueryExecutionAndTransactionTest`: Prepared statements, `commit` / `rollback`, inline cell updates, `EXPLAIN` plans, and error handling.
- `ImportExportTest`: CSV/JSON preview, column mapping, null markers, batched imports, and streaming exports.
- `SchemaComparisonAndBackupTest`: Metadata inspection (PKs, FKs, indexes), schema diffing, migration SQL generation, and verified SQLite online backup/restore.

Run all tests with:
```powershell
mvn clean test
```

---

## Windows Packaging

Packaging uses `jpackage` and WiX Toolset 3.14 via [scripts/build-windows-installer.ps1](scripts/build-windows-installer.ps1):

```powershell
.\scripts\build-windows-installer.ps1
```

Outputs `dist/DataForge Studio-1.0.0.exe` with:
- Bundled Java 21 runtime & all JDBC drivers
- Custom application icon (`src/main/resources/icons/dataforge.ico`)
- Start Menu & Desktop shortcut options
- Standard Windows uninstaller

---

## Known Limitations

- PostgreSQL and MySQL/MariaDB backup and restore workflows require `pg_dump` / `pg_restore` or `mysqldump` / `mysql` installed locally or configured in **Settings**.
- Inline cell editing in the Query Result Grid requires a single-table `SELECT` whose result columns include all primary key columns.
- Automated tests execute live database operations against temporary SQLite databases; PostgreSQL, MySQL, MariaDB, and SQL Server server integrations are covered for driver inclusion, JDBC URL/SSL configuration, and dialect SQL generation without requiring external database servers in CI.

---

## Future Roadmap

- SSH tunnel support for remote connections
- Light/High-contrast theme variants
- Visual query builder and scheduled local backups

---

## License

This project is licensed under the **MIT License** — Copyright (c) 2026 `maniraja7806-afk`. See [LICENSE](LICENSE) for the full license text.
