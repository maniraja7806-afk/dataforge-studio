package com.dataforge.studio.security;

/**
 * Protects and unprotects sensitive credential strings such as database passwords.
 */
public interface CredentialVault {

    /**
     * Encrypts or protects a plaintext secret for local persistence.
     *
     * @param plaintext raw password (never persisted directly)
     * @return protected representation safe to store in local SQLite metadata
     */
    String protect(String plaintext);

    /**
     * Decrypts a previously protected secret back into plaintext in memory.
     *
     * @param protectedValue stored protected token
     * @return plaintext secret, or empty string if input is null/blank
     */
    String unprotect(String protectedValue);

    /**
     * @return human-readable name of the active credential protection mechanism
     */
    String getMechanismName();
}
