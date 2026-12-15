# DataForge Studio Architecture

DataForge Studio uses a layered Maven architecture separating UI controllers, application services, JDBC dialects/sessions, SQL parsing/formatting, and local SQLite persistence.

## Package Overview

| Package | Responsibility |
| --- | --- |
| `com.dataforge.studio.app` | `DataForgeLauncher` (classpath bootstrap for `jpackage`) and `DataForgeApp` (JavaFX lifecycle & scene shortcuts). |
| `com.dataforge.studio.controller` | `MainWindowController`, `ConnectionDialog`, `SettingsDialog`. |
| `com.dataforge.studio.service` | `DataForgeContext` service container wiring repositories, security vault, JDBC manager, and worker executor. |
| `com.dataforge.studio.model` | Domain models (`ConnectionProfile`, `DatabaseEngine`, `TableMetadata`, `QueryExecutionResult`, `SchemaDiffResult`, `AppSettings`, etc.). |
| `com.dataforge.studio.database.dialect` | `SqlDialect` abstraction and implementations (`SqliteDialect`, `PostgreSqlDialect`, `MySqlDialect`, `MariaDbDialect`, `SqlServerDialect`). |
| `com.dataforge.studio.database.connection` | `ConnectionManager` and `ActiveConnectionSession` managing HikariCP pools and stateful transaction sessions. |
| `com.dataforge.studio.database.metadata` | `MetadataService` inspecting catalogs, schemas, tables, views, columns, indexes, foreign keys, triggers, sequences, functions, and procedures. |
| `com.dataforge.studio.query.parser` | `SqlAnalysisService` powered by JSqlParser for script splitting, query classification, table extraction, and destructive-SQL checks. |
| `com.dataforge.studio.query.formatter` | `SqlFormatter` for token-aware keyword casing and multi-line / compact SQL formatting. |
| `com.dataforge.studio.query.execution` | `QueryExecutionService` executing statements/scripts, `PreparedStatement` updates, `EXPLAIN` plans, and recording history. |
| `com.dataforge.studio.editor` | `SqlEditorTab` (RichTextFX `CodeArea`, highlighting, bracket matching, autocomplete, find/replace). |
| `com.dataforge.studio.results` | `ResultGridPane` (filtering, sorting, pagination, `<NULL>` rendering, inline transactional edits, exports). |
| `com.dataforge.studio.table` | `TableDataPane` (CRUD record viewer) and `TableDesignerPane` (visual DDL builder). |
| `com.dataforge.studio.diagram` | `ErDiagramPane` (interactive entity cards, FK curves, zoom/pan, layout persistence, PNG/SVG export). |
| `com.dataforge.studio.importer` / `export` | Streaming/batched CSV, JSON, and SQL import wizard and data exporters. |
| `com.dataforge.studio.migration` | `SchemaComparisonService` and `SchemaComparisonPane` for live schema diffs and reviewable migration DDL. |
| `com.dataforge.studio.backup` | `BackupRestoreService` and `BackupRestorePane` for engine-specific backup and restore workflows. |
| `com.dataforge.studio.security` | `CredentialVault`, `WindowsDpapiCredentialVault`, and `CredentialMasker`. |
| `com.dataforge.studio.repository` | `MetadataDatabase` (SQLite WAL + versioned migrations) and DAO repositories. |

## Threading Model

- All JDBC connection tests, connections, metadata queries, SQL executions, schema comparisons, imports/exports, and backups execute on `DataForgeContext.getBackgroundExecutor()`.
- UI state updates are marshaled back onto the JavaFX Application Thread via `Platform.runLater(...)`.
- Each active SQL editor tab maintains a reference to its bound `ActiveConnectionSession` so queries are never routed to an unintended connection.
