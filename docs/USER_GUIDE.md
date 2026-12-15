# DataForge Studio User Guide

## 1. Managing Database Connections

1. Click **+ Connection** in the toolbar (or **Database -> New Connection...**).
2. Choose a **Database Engine** (`SQLite`, `PostgreSQL`, `MySQL`, `MariaDB`, or `Microsoft SQL Server`).
3. Enter connection details:
   - For **SQLite**: click **Browse...** to select or create a `.db` / `.sqlite` file, or enter `:memory:`.
   - For **Server Engines**: enter Host, Port, Database Name, Username, Password, SSL options, and Connection Timeout.
   - Optionally check **Use custom JDBC URL** to supply a full JDBC connection string.
4. Click **Test Connection** to verify real connectivity and server version before saving.
5. Click **Save**. Passwords are protected with **Windows DPAPI** (`CryptProtectData`).

Right-click any connection in the **Databases** sidebar to **Connect**, **Disconnect**, **Reconnect**, **Edit**, **Rename**, **Duplicate**, **Mark as Favorite**, or **Delete**.

## 2. Exploring Schemas & Managing Data

- Expand a connected server in the **Databases** tree to browse databases, schemas, tables, views, indexes, functions, procedures, triggers, and sequences.
- Select any object to view its properties, column definitions, and indexes in the **Properties** inspector on the right.
- Double-click a table (or right-click -> **View Records**) to open the **Table Data Viewer**:
  - Filter with SQL `WHERE` predicates and sort via `ORDER BY`.
  - Double-click any cell (on tables with a primary key) to edit its value in a transaction.
  - Use **+ Insert Row**, **Duplicate**, and **Delete Selected** (confirmation required).
- Right-click **Tables** (or choose **Database -> Create Table Designer...**) to open the visual **Table Designer**, review the generated DDL, and apply changes.

## 3. ER Diagram Designer

- Open via **ER Diagram** in the toolbar or right-click a schema in the explorer.
- Diagrams are built from real JDBC table and foreign-key metadata.
- Drag entity cards to arrange them, hold `Ctrl` + scroll wheel to zoom, add manual relationships, save layouts locally, or export to **PNG** or **SVG**.

## 4. Import & Export Studio

- **Export**: From any Result Grid or Table context menu, export to **CSV**, **JSON**, or **SQL INSERT** statements. Large tables stream directly from JDBC.
- **Import**: Open **Import** in the toolbar (**File -> Import Data...**), choose CSV, JSON, or a `.sql` script, configure delimiter/encoding/null marker/batch size, **Preview File**, map columns, and confirm execution.

## 5. Schema Comparison & Backup

- **Schema Diff**: Open **Schema Diff** in the toolbar, choose Source and Target active connections, click **Compare Schemas**, inspect differences, review the generated migration SQL, and confirm before applying.
- **Backup & Restore**: Open **Backup** in the toolbar. SQLite uses `VACUUM INTO` with header verification; PostgreSQL and MySQL/MariaDB check for `pg_dump` / `mysqldump` on `PATH` or configured in **Settings**.
