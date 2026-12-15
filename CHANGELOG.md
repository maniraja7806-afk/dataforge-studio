# Changelog

All notable changes to **DataForge Studio** will be documented in this file.

## [1.0.0] - 2026-12-15

### Added
- **Application Shell & Theme**: JavaFX 21 Graphite Dark UI with resizable panels, top menu bar, action toolbar, left explorer sidebar, multi-tab center workspace, right object inspector & query analysis panel, and bottom log/history/status bar.
- **Local Metadata Store**: SQLite metadata database (`dataforge-metadata.db`) with versioned migrations covering `connections`, `connection_groups`, `saved_queries`, `query_history`, `query_snippets`, `favorites`, `schema_diagrams`, `application_settings`, `export_history`, and `migration_history`.
- **Credential Security**: Windows DPAPI (`CryptProtectData` / `CryptUnprotectData` via JNA) credential protection, credential-free JSON connection profile export, and automatic masking in logs and query history.
- **Multi-Engine JDBC Architecture**: Modular `SqlDialect`, `ConnectionManager`, HikariCP pooling, and JDBC driver integration for SQLite, PostgreSQL, MySQL, MariaDB, and Microsoft SQL Server.
- **Database Explorer & Inspector**: Hierarchical tree for databases, schemas, tables, views, indexes, functions, procedures, triggers, and sequences, with context-menu DDL generation, rename/drop confirmation, and export.
- **SQL Editor & Execution Engine**: RichTextFX multi-tab editor with SQL syntax highlighting, line numbers, bracket matching, auto-indent, find/replace, configurable SQL formatting, metadata-driven autocomplete, JSqlParser inspection, cancellation, query timeout, and multi-result-set execution.
- **Result Grid & Table Management**: Interactive sorting, filtering, pagination, `<NULL>` visualization, clipboard copy, inline transactional editing, visual Table Designer, and Table Data Viewer.
- **ER Diagram Designer**: Auto-generated diagrams from real JDBC foreign keys, draggable entity cards, zoom/pan, manual relationships, persisted layouts, and PNG/SVG export.
- **Import / Export & Schema Tools**: Streaming CSV/JSON export, SQL INSERT and schema DDL export, preview-first CSV/JSON/SQL Import Studio, Schema Comparison with reviewable migration SQL, Transaction Manager, Query Analysis (`EXPLAIN`), and Backup & Restore workflows.
- **Windows Packaging**: `jpackage` build scripts and application icon for standalone Windows installer generation.
