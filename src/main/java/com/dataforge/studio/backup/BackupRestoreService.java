package com.dataforge.studio.backup;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.database.connection.ConnectionManager;
import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.model.ConnectionProfile;
import com.dataforge.studio.model.DatabaseEngine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Engine-specific backup and restore workflows with tool pre-checks,
 * environment-based credential passing, and post-backup verification.
 */
public class BackupRestoreService {

    public record BackupResult(boolean success, String message, Path outputFile, List<String> warnings) {
    }

    private final ConnectionManager connectionManager;

    public BackupRestoreService(ConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    public Optional<Path> resolveToolPath(DatabaseEngine engine, boolean restore, AppSettings settings) {
        String custom = switch (engine) {
            case POSTGRESQL -> settings != null ? settings.getPgDumpPath() : "";
            case MYSQL, MARIADB -> settings != null ? settings.getMysqldumpPath() : "";
            default -> "";
        };
        if (custom != null && !custom.isBlank()) {
            Path p = Path.of(custom.trim());
            if (Files.isExecutable(p) || Files.exists(p)) {
                return Optional.of(p);
            }
        }
        String exeName = switch (engine) {
            case POSTGRESQL -> restore ? "pg_restore.exe" : "pg_dump.exe";
            case MYSQL, MARIADB -> restore ? "mysql.exe" : "mysqldump.exe";
            default -> "";
        };
        if (exeName.isEmpty()) {
            return Optional.empty();
        }
        return findOnPath(exeName);
    }

    public BackupResult backup(ActiveConnectionSession session,
                               Path targetFile,
                               AppSettings settings,
                               Consumer<String> progressLog) {
        List<String> warnings = new ArrayList<>();
        ConnectionProfile profile = session.getProfile();
        DatabaseEngine engine = profile.getEngine();

        try {
            if (targetFile.getParent() != null) {
                Files.createDirectories(targetFile.getParent());
            }
            return switch (engine) {
                case SQLITE -> backupSqlite(session, targetFile, progressLog, warnings);
                case POSTGRESQL -> backupPostgres(session, targetFile, settings, progressLog, warnings);
                case MYSQL, MARIADB -> backupMysql(session, targetFile, settings, progressLog, warnings);
                case SQLSERVER -> backupSqlServer(session, targetFile, progressLog, warnings);
            };
        } catch (Exception e) {
            return new BackupResult(false, "Backup failed: " + e.getMessage(), targetFile, warnings);
        }
    }

    public BackupResult restore(ActiveConnectionSession session,
                                Path sourceFile,
                                AppSettings settings,
                                Consumer<String> progressLog) {
        List<String> warnings = new ArrayList<>();
        if (!Files.exists(sourceFile)) {
            return new BackupResult(false, "Backup file does not exist: " + sourceFile, sourceFile, warnings);
        }
        DatabaseEngine engine = session.getEngine();
        try {
            return switch (engine) {
                case SQLITE -> restoreSqlite(session, sourceFile, progressLog, warnings);
                case POSTGRESQL -> restorePostgres(session, sourceFile, settings, progressLog, warnings);
                case MYSQL, MARIADB -> restoreMysql(session, sourceFile, settings, progressLog, warnings);
                case SQLSERVER -> restoreSqlServer(session, sourceFile, progressLog, warnings);
            };
        } catch (Exception e) {
            return new BackupResult(false, "Restore failed: " + e.getMessage(), sourceFile, warnings);
        }
    }

    private BackupResult backupSqlite(ActiveConnectionSession session, Path targetFile,
                                      Consumer<String> log, List<String> warnings) throws SQLException, IOException {
        String dbName = session.getProfile().getDatabaseName();
        if (":memory:".equalsIgnoreCase(dbName)) {
            return new BackupResult(false, "In-memory SQLite databases cannot be backed up to disk directly via VACUUM INTO if unnamed; save to a file first or export SQL.", targetFile, warnings);
        }
        if (Files.exists(targetFile)) {
            Files.delete(targetFile);
        }
        log.accept("Executing SQLite online backup via VACUUM INTO...");
        String escapedPath = targetFile.toAbsolutePath().toString().replace("'", "''");
        try (Statement st = session.getSessionConnection().createStatement()) {
            st.execute("VACUUM INTO '" + escapedPath + "'");
        }
        if (!Files.exists(targetFile) || Files.size(targetFile) < 100) {
            return new BackupResult(false, "Backup file verification failed (missing or empty).", targetFile, warnings);
        }
        byte[] header = new byte[16];
        try (var in = Files.newInputStream(targetFile)) {
            int read = in.read(header);
            if (read < 15 || !new String(header, 0, 15, StandardCharsets.US_ASCII).equals("SQLite format 3")) {
                return new BackupResult(false, "Backup verification failed: invalid SQLite header.", targetFile, warnings);
            }
        }
        log.accept("Backup verified (" + Files.size(targetFile) + " bytes).");
        return new BackupResult(true, "SQLite backup completed and verified.", targetFile, warnings);
    }

    private BackupResult restoreSqlite(ActiveConnectionSession session, Path sourceFile,
                                       Consumer<String> log, List<String> warnings) throws IOException, SQLException {
        byte[] header = new byte[16];
        try (var in = Files.newInputStream(sourceFile)) {
            int read = in.read(header);
            if (read < 15 || !new String(header, 0, 15, StandardCharsets.US_ASCII).equals("SQLite format 3")) {
                return new BackupResult(false, "Source file is not a valid SQLite database.", sourceFile, warnings);
            }
        }
        String targetDb = session.getProfile().getDatabaseName();
        if (":memory:".equalsIgnoreCase(targetDb)) {
            return new BackupResult(false, "Cannot overwrite an :memory: SQLite connection.", sourceFile, warnings);
        }
        Path targetPath = Path.of(targetDb);
        log.accept("Disconnecting active SQLite session before restore...");
        connectionManager.disconnect(session.getProfile().getId());
        Files.copy(sourceFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
        log.accept("Reconnecting restored SQLite database...");
        connectionManager.connect(session.getProfile());
        return new BackupResult(true, "SQLite database restored and reconnected.", targetPath, warnings);
    }

    private BackupResult backupPostgres(ActiveConnectionSession session, Path targetFile, AppSettings settings,
                                        Consumer<String> log, List<String> warnings) throws IOException, InterruptedException {
        Optional<Path> pgDump = resolveToolPath(DatabaseEngine.POSTGRESQL, false, settings);
        if (pgDump.isEmpty()) {
            return new BackupResult(false,
                    "pg_dump.exe was not found on PATH or in Settings. Please install PostgreSQL client tools or configure pg_dump path in Settings.",
                    targetFile, warnings);
        }
        ConnectionProfile p = session.getProfile();
        List<String> cmd = List.of(
                pgDump.get().toString(),
                "-h", p.getHost(),
                "-p", String.valueOf(p.getPort()),
                "-U", p.getUsername(),
                "-F", "c",
                "-f", targetFile.toAbsolutePath().toString(),
                p.getDatabaseName()
        );
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("PGPASSWORD", connectionManager.resolvePassword(p));
        pb.redirectErrorStream(true);
        log.accept("Running pg_dump...");
        int exit = runProcessWithOutput(pb, log);
        if (exit != 0 || !Files.exists(targetFile) || Files.size(targetFile) == 0) {
            return new BackupResult(false, "pg_dump exited with code " + exit, targetFile, warnings);
        }
        return new BackupResult(true, "PostgreSQL backup completed (" + Files.size(targetFile) + " bytes).", targetFile, warnings);
    }

    private BackupResult restorePostgres(ActiveConnectionSession session, Path sourceFile, AppSettings settings,
                                         Consumer<String> log, List<String> warnings) throws IOException, InterruptedException {
        Optional<Path> pgRestore = resolveToolPath(DatabaseEngine.POSTGRESQL, true, settings);
        if (pgRestore.isEmpty()) {
            return new BackupResult(false,
                    "pg_restore.exe was not found on PATH. Install PostgreSQL client tools.",
                    sourceFile, warnings);
        }
        ConnectionProfile p = session.getProfile();
        List<String> cmd = List.of(
                pgRestore.get().toString(),
                "-h", p.getHost(),
                "-p", String.valueOf(p.getPort()),
                "-U", p.getUsername(),
                "-d", p.getDatabaseName(),
                "--clean", "--if-exists",
                sourceFile.toAbsolutePath().toString()
        );
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("PGPASSWORD", connectionManager.resolvePassword(p));
        pb.redirectErrorStream(true);
        int exit = runProcessWithOutput(pb, log);
        if (exit != 0) {
            return new BackupResult(false, "pg_restore exited with code " + exit, sourceFile, warnings);
        }
        return new BackupResult(true, "PostgreSQL restore completed.", sourceFile, warnings);
    }

    private BackupResult backupMysql(ActiveConnectionSession session, Path targetFile, AppSettings settings,
                                     Consumer<String> log, List<String> warnings) throws IOException, InterruptedException {
        Optional<Path> mysqldump = resolveToolPath(session.getEngine(), false, settings);
        if (mysqldump.isEmpty()) {
            return new BackupResult(false,
                    "mysqldump.exe was not found on PATH or in Settings.",
                    targetFile, warnings);
        }
        ConnectionProfile p = session.getProfile();
        List<String> cmd = List.of(
                mysqldump.get().toString(),
                "-h", p.getHost(),
                "-P", String.valueOf(p.getPort()),
                "-u", p.getUsername(),
                "--single-transaction",
                "--routines",
                "--triggers",
                "--result-file=" + targetFile.toAbsolutePath(),
                p.getDatabaseName()
        );
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("MYSQL_PWD", connectionManager.resolvePassword(p));
        pb.redirectErrorStream(true);
        log.accept("Running mysqldump...");
        int exit = runProcessWithOutput(pb, log);
        if (exit != 0 || !Files.exists(targetFile) || Files.size(targetFile) == 0) {
            return new BackupResult(false, "mysqldump exited with code " + exit, targetFile, warnings);
        }
        return new BackupResult(true, "MySQL/MariaDB backup completed (" + Files.size(targetFile) + " bytes).", targetFile, warnings);
    }

    private BackupResult restoreMysql(ActiveConnectionSession session, Path sourceFile, AppSettings settings,
                                      Consumer<String> log, List<String> warnings) throws IOException, InterruptedException {
        Optional<Path> mysql = resolveToolPath(session.getEngine(), true, settings);
        if (mysql.isEmpty()) {
            return new BackupResult(false, "mysql.exe was not found on PATH.", sourceFile, warnings);
        }
        ConnectionProfile p = session.getProfile();
        List<String> cmd = List.of(
                mysql.get().toString(),
                "-h", p.getHost(),
                "-P", String.valueOf(p.getPort()),
                "-u", p.getUsername(),
                p.getDatabaseName()
        );
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("MYSQL_PWD", connectionManager.resolvePassword(p));
        pb.redirectInput(sourceFile.toFile());
        pb.redirectErrorStream(true);
        int exit = runProcessWithOutput(pb, log);
        if (exit != 0) {
            return new BackupResult(false, "mysql restore exited with code " + exit, sourceFile, warnings);
        }
        return new BackupResult(true, "MySQL/MariaDB restore completed.", sourceFile, warnings);
    }

    private BackupResult backupSqlServer(ActiveConnectionSession session, Path targetFile,
                                         Consumer<String> log, List<String> warnings) throws SQLException {
        String db = session.getActiveDatabase();
        String escapedPath = targetFile.toAbsolutePath().toString().replace("'", "''");
        String sql = "BACKUP DATABASE " + session.getEngine().quoteIdentifier(db)
                + " TO DISK = N'" + escapedPath + "' WITH FORMAT, INIT";
        log.accept("Executing SQL Server BACKUP DATABASE...");
        Connection conn = session.getSessionConnection();
        try (Statement st = conn.createStatement()) {
            st.execute(sql);
        }
        warnings.add("SQL Server writes backup files to the SQL Server host filesystem.");
        return new BackupResult(true, "SQL Server BACKUP DATABASE command completed.", targetFile, warnings);
    }

    private BackupResult restoreSqlServer(ActiveConnectionSession session, Path sourceFile,
                                          Consumer<String> log, List<String> warnings) throws SQLException {
        String db = session.getActiveDatabase();
        String escapedPath = sourceFile.toAbsolutePath().toString().replace("'", "''");
        String sql = "RESTORE DATABASE " + session.getEngine().quoteIdentifier(db)
                + " FROM DISK = N'" + escapedPath + "' WITH REPLACE";
        log.accept("Executing SQL Server RESTORE DATABASE...");
        try (Statement st = session.getSessionConnection().createStatement()) {
            st.execute(sql);
        }
        return new BackupResult(true, "SQL Server RESTORE DATABASE completed.", sourceFile, warnings);
    }

    private int runProcessWithOutput(ProcessBuilder pb, Consumer<String> log) throws IOException, InterruptedException {
        Process process = pb.start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.accept(line);
            }
        }
        return process.waitFor();
    }

    private Optional<Path> findOnPath(String executable) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return Optional.empty();
        }
        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) continue;
            Path candidate = Path.of(dir.trim(), executable);
            if (Files.exists(candidate) && Files.isExecutable(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
