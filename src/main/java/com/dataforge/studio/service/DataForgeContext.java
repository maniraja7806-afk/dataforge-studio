package com.dataforge.studio.service;

import com.dataforge.studio.backup.BackupRestoreService;
import com.dataforge.studio.database.connection.ConnectionManager;
import com.dataforge.studio.database.metadata.MetadataService;
import com.dataforge.studio.export.DataExportService;
import com.dataforge.studio.importer.DataImportService;
import com.dataforge.studio.migration.SchemaComparisonService;
import com.dataforge.studio.model.AppSettings;
import com.dataforge.studio.query.execution.QueryExecutionService;
import com.dataforge.studio.query.formatter.SqlFormatter;
import com.dataforge.studio.query.parser.SqlAnalysisService;
import com.dataforge.studio.repository.AuditHistoryRepository;
import com.dataforge.studio.repository.ConnectionRepository;
import com.dataforge.studio.repository.DiagramRepository;
import com.dataforge.studio.repository.MetadataDatabase;
import com.dataforge.studio.repository.QueryHistoryRepository;
import com.dataforge.studio.repository.SavedQueryRepository;
import com.dataforge.studio.repository.SettingsRepository;
import com.dataforge.studio.repository.SnippetRepository;
import com.dataforge.studio.security.CredentialVault;
import com.dataforge.studio.security.WindowsDpapiCredentialVault;

import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Central service container wiring repositories, security vault, JDBC management,
 * SQL engines, and background execution threads.
 */
public class DataForgeContext implements AutoCloseable {

    private final MetadataDatabase metadataDatabase;
    private final CredentialVault credentialVault;
    private final ConnectionRepository connectionRepository;
    private final SavedQueryRepository savedQueryRepository;
    private final QueryHistoryRepository queryHistoryRepository;
    private final SnippetRepository snippetRepository;
    private final SettingsRepository settingsRepository;
    private final DiagramRepository diagramRepository;
    private final AuditHistoryRepository auditHistoryRepository;

    private final ConnectionManager connectionManager;
    private final MetadataService metadataService;
    private final SqlAnalysisService sqlAnalysisService;
    private final SqlFormatter sqlFormatter;
    private final QueryExecutionService queryExecutionService;
    private final DataExportService dataExportService;
    private final DataImportService dataImportService;
    private final SchemaComparisonService schemaComparisonService;
    private final BackupRestoreService backupRestoreService;

    private final ExecutorService backgroundExecutor;
    private AppSettings settings;

    public DataForgeContext() {
        this(new MetadataDatabase(), new WindowsDpapiCredentialVault());
    }

    public DataForgeContext(Path dbPath, CredentialVault vault) {
        this(new MetadataDatabase(dbPath), vault);
    }

    public DataForgeContext(MetadataDatabase metadataDatabase, CredentialVault credentialVault) {
        this.metadataDatabase = metadataDatabase;
        this.credentialVault = credentialVault;
        this.connectionRepository = new ConnectionRepository(metadataDatabase);
        this.savedQueryRepository = new SavedQueryRepository(metadataDatabase);
        this.queryHistoryRepository = new QueryHistoryRepository(metadataDatabase);
        this.snippetRepository = new SnippetRepository(metadataDatabase);
        this.settingsRepository = new SettingsRepository(metadataDatabase);
        this.diagramRepository = new DiagramRepository(metadataDatabase);
        this.auditHistoryRepository = new AuditHistoryRepository(metadataDatabase);

        this.connectionManager = new ConnectionManager(connectionRepository, credentialVault);
        this.metadataService = new MetadataService();
        this.sqlAnalysisService = new SqlAnalysisService();
        this.sqlFormatter = new SqlFormatter();
        this.queryExecutionService = new QueryExecutionService(sqlAnalysisService, queryHistoryRepository);
        this.dataExportService = new DataExportService(auditHistoryRepository, metadataService);
        this.dataImportService = new DataImportService();
        this.schemaComparisonService = new SchemaComparisonService(metadataService, auditHistoryRepository);
        this.backupRestoreService = new BackupRestoreService(connectionManager);

        this.settings = settingsRepository.load();
        if (this.settings.getHistoryRetentionDays() > 0) {
            this.queryHistoryRepository.purgeOlderThanDays(this.settings.getHistoryRetentionDays());
        }
        this.backgroundExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "dataforge-worker");
            t.setDaemon(true);
            return t;
        });
    }

    public MetadataDatabase getMetadataDatabase() {
        return metadataDatabase;
    }

    public CredentialVault getCredentialVault() {
        return credentialVault;
    }

    public ConnectionRepository getConnectionRepository() {
        return connectionRepository;
    }

    public SavedQueryRepository getSavedQueryRepository() {
        return savedQueryRepository;
    }

    public QueryHistoryRepository getQueryHistoryRepository() {
        return queryHistoryRepository;
    }

    public SnippetRepository getSnippetRepository() {
        return snippetRepository;
    }

    public SettingsRepository getSettingsRepository() {
        return settingsRepository;
    }

    public DiagramRepository getDiagramRepository() {
        return diagramRepository;
    }

    public AuditHistoryRepository getAuditHistoryRepository() {
        return auditHistoryRepository;
    }

    public ConnectionManager getConnectionManager() {
        return connectionManager;
    }

    public MetadataService getMetadataService() {
        return metadataService;
    }

    public SqlAnalysisService getSqlAnalysisService() {
        return sqlAnalysisService;
    }

    public SqlFormatter getSqlFormatter() {
        return sqlFormatter;
    }

    public QueryExecutionService getQueryExecutionService() {
        return queryExecutionService;
    }

    public DataExportService getDataExportService() {
        return dataExportService;
    }

    public DataImportService getDataImportService() {
        return dataImportService;
    }

    public SchemaComparisonService getSchemaComparisonService() {
        return schemaComparisonService;
    }

    public BackupRestoreService getBackupRestoreService() {
        return backupRestoreService;
    }

    public ExecutorService getBackgroundExecutor() {
        return backgroundExecutor;
    }

    public AppSettings getSettings() {
        return settings;
    }

    public void updateSettings(AppSettings newSettings) {
        this.settings = newSettings;
        settingsRepository.save(newSettings);
    }

    @Override
    public void close() {
        connectionManager.closeAll();
        backgroundExecutor.shutdownNow();
    }
}
