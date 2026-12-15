package com.dataforge.studio.security;

import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Crypt32Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Protects database passwords using the Windows Data Protection API (DPAPI) via JNA.
 * Secrets are encrypted under the current Windows user's DPAPI key and never stored in plaintext.
 */
public class WindowsDpapiCredentialVault implements CredentialVault {

    private static final Logger LOG = LoggerFactory.getLogger(WindowsDpapiCredentialVault.class);
    private static final String DPAPI_PREFIX = "DPAPI:";

    @Override
    public String protect(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return "";
        }
        if (!Platform.isWindows()) {
            throw new UnsupportedOperationException(
                    "Windows DPAPI credential protection requires a Windows host.");
        }
        byte[] raw = plaintext.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = Crypt32Util.cryptProtectData(raw);
        return DPAPI_PREFIX + Base64.getEncoder().encodeToString(encrypted);
    }

    @Override
    public String unprotect(String protectedValue) {
        if (protectedValue == null || protectedValue.isBlank()) {
            return "";
        }
        if (!protectedValue.startsWith(DPAPI_PREFIX)) {
            LOG.warn("Refusing to read unprotected credential format; re-entry required.");
            return "";
        }
        if (!Platform.isWindows()) {
            throw new UnsupportedOperationException(
                    "Windows DPAPI credential unprotection requires a Windows host.");
        }
        try {
            String base64 = protectedValue.substring(DPAPI_PREFIX.length());
            byte[] encrypted = Base64.getDecoder().decode(base64);
            byte[] decrypted = Crypt32Util.cryptUnprotectData(encrypted);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOG.error("Failed to decrypt credential via Windows DPAPI: {}", e.getMessage());
            return "";
        }
    }

    @Override
    public String getMechanismName() {
        return "Windows DPAPI (CryptProtectData)";
    }
}
