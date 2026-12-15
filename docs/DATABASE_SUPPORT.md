# Database Engine Support

DataForge Studio implements a modular `SqlDialect` and JDBC driver architecture for five database engines.

| Engine | JDBC Driver | Default Port | Schemas | Sequences | Transactions | Backup / Restore Method |
| --- | --- | --- | --- | --- | --- | --- |
| **SQLite** | `org.sqlite:sqlite-jdbc` | N/A (File / `:memory:`) | Single (`main`) | No | Yes | Built-in `VACUUM INTO` & file copy verification |
| **PostgreSQL** | `org.postgresql:postgresql` | `5432` | Yes | Yes | Yes | `pg_dump` / `pg_restore` CLI tools |
| **MySQL** | `com.mysql:mysql-connector-j` | `3306` | Catalog-based | No | Yes | `mysqldump` / `mysql` CLI tools |
| **MariaDB** | `org.mariadb.jdbc:mariadb-java-client` | `3306` | Catalog-based | No | Yes | `mysqldump` / `mysql` CLI tools |
| **Microsoft SQL Server** | `com.microsoft.sqlserver:mssql-jdbc` | `1433` | Yes | Yes | Yes | T-SQL `BACKUP DATABASE` / `RESTORE DATABASE` |

## Connection Pooling & Sessions

- Server engines (PostgreSQL, MySQL, MariaDB, SQL Server) use **HikariCP** for background metadata inspection plus a dedicated JDBC session connection for stateful transaction control (`autoCommit`, `commit`, `rollback`) and query cancellation (`Statement.cancel()`).
- SQLite uses a dedicated JDBC connection configured with `PRAGMA foreign_keys = ON` and `PRAGMA busy_timeout = 5000` to avoid `SQLITE_BUSY` file-locking conflicts during metadata and DDL operations.

## SSL / TLS Configuration

- Enable **SSL / TLS** in the Connection Dialog and select the desired mode (`prefer`, `require`, `verify-ca`, `verify-full`, or `trust`).
- Each engine dialect maps SSL flags to the corresponding JDBC driver properties (`sslmode` for PostgreSQL, `useSSL` for MySQL, `sslMode` for MariaDB, `encrypt`/`trustServerCertificate` for SQL Server).
