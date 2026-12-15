package com.dataforge.studio.security;

import java.util.regex.Pattern;

/**
 * Utility methods for redacting passwords and sensitive tokens before logging or storing history.
 */
public final class CredentialMasker {

    private static final Pattern URL_PASSWORD_PARAM = Pattern.compile(
            "(?i)(password|pwd|secret|token|apikey|api_key)=([^;&\\s]+)");
    private static final Pattern URI_USER_PASS = Pattern.compile(
            "(://[^:/@\\s]+:)([^@\\s]+)(@)");
    private static final Pattern SQL_IDENTIFIED_BY = Pattern.compile(
            "(?i)(IDENTIFIED\\s+BY\\s+)'([^']*)'");
    private static final Pattern SQL_PASSWORD_ASSIGN = Pattern.compile(
            "(?i)(WITH\\s+PASSWORD\\s*=\\s*|PASSWORD\\s*=\\s*)'([^']*)'");

    private CredentialMasker() {
    }

    public static String maskJdbcUrl(String url) {
        if (url == null) {
            return "";
        }
        String masked = URL_PASSWORD_PARAM.matcher(url).replaceAll("$1=****");
        return URI_USER_PASS.matcher(masked).replaceAll("$1****$3");
    }

    public static String maskSqlCredentials(String sql) {
        if (sql == null) {
            return "";
        }
        String masked = SQL_IDENTIFIED_BY.matcher(sql).replaceAll("$1'****'");
        return SQL_PASSWORD_ASSIGN.matcher(masked).replaceAll("$1'****'");
    }

    public static String maskSecret(String secret) {
        if (secret == null || secret.isEmpty()) {
            return "";
        }
        return "****";
    }
}
