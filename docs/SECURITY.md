# Security Architecture & Guidelines

DataForge Studio is designed to run 100% locally on Windows without cloud accounts or external telemetry.

## Credential Protection

- **Windows DPAPI Encryption**: Connection passwords are protected using the native Windows Data Protection API (`CryptProtectData` / `CryptUnprotectData` via JNA `Crypt32Util`) inside `WindowsDpapiCredentialVault`.
- **No Plaintext Persistence**: Passwords are stored in the local SQLite `connections` table only with a `DPAPI:`-prefixed encrypted payload bound to the current Windows user account.
- **Credential-Free Profile Export**: Exporting connection profiles to JSON strips all encrypted and transient password fields via `@JsonIgnore` and explicit clearing on import.
- **Log & History Redaction**: `CredentialMasker` redacts `password=...`, URI `user:pass@host` credentials, and SQL `IDENTIFIED BY '...'` / `PASSWORD = '...'` clauses before logging or inserting into `query_history`.

## Safe SQL & Data Operations

- **Parameterized Queries**: Table data inserts, cell edits, row deletions, and batched CSV/JSON imports use JDBC `PreparedStatement` with bound parameters rather than string interpolation.
- **Destructive SQL Guards**: Statements such as `DROP`, `TRUNCATE`, `DELETE` without `WHERE`, `UPDATE` without `WHERE`, schema migration execution, and database restore require explicit user confirmation dialogs.
- **No Auto-Execution on Import**: Importing `.sql` scripts previews the file and reports statement counts and destructive operations without automatically running the script.
- **Transaction Safety**: Inline cell updates wrap single-row updates in a transaction and verify `affected == 1` before committing. Closing or disconnecting with uncommitted transaction changes prompts the user first.
- **External CLI Backup Credentials**: When invoking `pg_dump`, `pg_restore`, `mysqldump`, or `mysql`, passwords are supplied via process environment variables (`PGPASSWORD`, `MYSQL_PWD`) rather than command-line arguments.
