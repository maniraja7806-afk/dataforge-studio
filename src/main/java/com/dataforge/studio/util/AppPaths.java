package com.dataforge.studio.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Resolves standard local filesystem paths used by DataForge Studio.
 * Respects the {@code dataforge.home} system property for isolated test runs.
 */
public final class AppPaths {

    private static final String APP_DIR_NAME = "DataForgeStudio";

    private AppPaths() {
    }

    public static Path getAppDataDir() {
        String override = System.getProperty("dataforge.home");
        Path dir;
        if (override != null && !override.isBlank()) {
            dir = Paths.get(override);
        } else {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                dir = Paths.get(localAppData, APP_DIR_NAME);
            } else {
                dir = Paths.get(System.getProperty("user.home"), ".dataforge-studio");
            }
        }
        ensureDirectory(dir);
        return dir;
    }

    public static Path getMetadataDbPath() {
        return getAppDataDir().resolve("dataforge-metadata.db");
    }

    public static Path getLogsDir() {
        Path dir = getAppDataDir().resolve("logs");
        ensureDirectory(dir);
        return dir;
    }

    public static Path getDefaultExportsDir() {
        if (System.getProperty("dataforge.home") != null) {
            Path dir = getAppDataDir().resolve("exports");
            ensureDirectory(dir);
            return dir;
        }
        Path docsDir = Paths.get(System.getProperty("user.home"), "Documents", "DataForge Studio", "Exports");
        try {
            Files.createDirectories(docsDir);
            return docsDir;
        } catch (IOException e) {
            Path fallback = getAppDataDir().resolve("exports");
            ensureDirectory(fallback);
            return fallback;
        }
    }

    public static Path getDefaultBackupsDir() {
        if (System.getProperty("dataforge.home") != null) {
            Path dir = getAppDataDir().resolve("backups");
            ensureDirectory(dir);
            return dir;
        }
        Path docsDir = Paths.get(System.getProperty("user.home"), "Documents", "DataForge Studio", "Backups");
        try {
            Files.createDirectories(docsDir);
            return docsDir;
        } catch (IOException e) {
            Path fallback = getAppDataDir().resolve("backups");
            ensureDirectory(fallback);
            return fallback;
        }
    }

    public static void ensureDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create application directory: " + dir, e);
        }
    }
}
