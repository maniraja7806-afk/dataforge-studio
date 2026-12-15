package com.dataforge.studio.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;

/**
 * Represents a configured database connection profile.
 * Plaintext passwords are never serialized to JSON or stored unencrypted in SQLite.
 */
public class ConnectionProfile {

    public enum Status {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR
    }

    private long id;
    private String name;
    private DatabaseEngine engine = DatabaseEngine.SQLITE;
    private String host = "localhost";
    private int port;
    private String databaseName = "";
    private String username = "";

    @JsonIgnore
    private String encryptedPassword = "";

    @JsonIgnore
    private transient String transientPassword;

    private String customJdbcUrl = "";
    private boolean useCustomJdbcUrl;
    private boolean sslEnabled;
    private String sslMode = "prefer";
    private int connectionTimeoutSeconds = 15;
    private Long groupId;
    private String groupName = "Local";
    private boolean favorite;
    private String colorTag = "#3B82F6";
    private Instant createdAt;
    private Instant updatedAt;
    private Instant lastConnectedAt;

    @JsonIgnore
    private transient Status status = Status.DISCONNECTED;

    @JsonIgnore
    private transient String lastError;

    public ConnectionProfile() {
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public DatabaseEngine getEngine() {
        return engine;
    }

    public void setEngine(DatabaseEngine engine) {
        this.engine = engine;
        if (this.port <= 0 && engine != null) {
            this.port = engine.getDefaultPort();
        }
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public String getDatabaseName() {
        return databaseName;
    }

    public void setDatabaseName(String databaseName) {
        this.databaseName = databaseName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    @JsonIgnore
    public String getEncryptedPassword() {
        return encryptedPassword;
    }

    @JsonIgnore
    public void setEncryptedPassword(String encryptedPassword) {
        this.encryptedPassword = encryptedPassword;
    }

    @JsonIgnore
    public String getTransientPassword() {
        return transientPassword;
    }

    @JsonIgnore
    public void setTransientPassword(String transientPassword) {
        this.transientPassword = transientPassword;
    }

    public String getCustomJdbcUrl() {
        return customJdbcUrl;
    }

    public void setCustomJdbcUrl(String customJdbcUrl) {
        this.customJdbcUrl = customJdbcUrl;
    }

    public boolean isUseCustomJdbcUrl() {
        return useCustomJdbcUrl;
    }

    public void setUseCustomJdbcUrl(boolean useCustomJdbcUrl) {
        this.useCustomJdbcUrl = useCustomJdbcUrl;
    }

    public boolean isSslEnabled() {
        return sslEnabled;
    }

    public void setSslEnabled(boolean sslEnabled) {
        this.sslEnabled = sslEnabled;
    }

    public String getSslMode() {
        return sslMode;
    }

    public void setSslMode(String sslMode) {
        this.sslMode = sslMode;
    }

    public int getConnectionTimeoutSeconds() {
        return connectionTimeoutSeconds;
    }

    public void setConnectionTimeoutSeconds(int connectionTimeoutSeconds) {
        this.connectionTimeoutSeconds = connectionTimeoutSeconds;
    }

    public Long getGroupId() {
        return groupId;
    }

    public void setGroupId(Long groupId) {
        this.groupId = groupId;
    }

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    public boolean isFavorite() {
        return favorite;
    }

    public void setFavorite(boolean favorite) {
        this.favorite = favorite;
    }

    public String getColorTag() {
        return colorTag;
    }

    public void setColorTag(String colorTag) {
        this.colorTag = colorTag;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getLastConnectedAt() {
        return lastConnectedAt;
    }

    public void setLastConnectedAt(Instant lastConnectedAt) {
        this.lastConnectedAt = lastConnectedAt;
    }

    @JsonIgnore
    public Status getStatus() {
        return status;
    }

    @JsonIgnore
    public void setStatus(Status status) {
        this.status = status;
    }

    @JsonIgnore
    public String getLastError() {
        return lastError;
    }

    @JsonIgnore
    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public ConnectionProfile copy(String newName) {
        ConnectionProfile copy = new ConnectionProfile();
        copy.setName(newName);
        copy.setEngine(this.engine);
        copy.setHost(this.host);
        copy.setPort(this.port);
        copy.setDatabaseName(this.databaseName);
        copy.setUsername(this.username);
        copy.setEncryptedPassword(this.encryptedPassword);
        copy.setTransientPassword(this.transientPassword);
        copy.setCustomJdbcUrl(this.customJdbcUrl);
        copy.setUseCustomJdbcUrl(this.useCustomJdbcUrl);
        copy.setSslEnabled(this.sslEnabled);
        copy.setSslMode(this.sslMode);
        copy.setConnectionTimeoutSeconds(this.connectionTimeoutSeconds);
        copy.setGroupId(this.groupId);
        copy.setGroupName(this.groupName);
        copy.setFavorite(false);
        copy.setColorTag(this.colorTag);
        return copy;
    }

    @Override
    public String toString() {
        return name == null ? "Unnamed Connection" : name;
    }
}
