package com.fincore.notification_service.email;

import java.util.Locale;

/**
 * Masks sensitive banking and PII fields before persisting logs, dispatching alerts, or rendering emails.
 */
public final class SensitiveMaskingUtil {

    private SensitiveMaskingUtil() {
    }

    public static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return "XXXX-XXXX";
        }
        String trimmed = accountNumber.trim();
        String digits = trimmed.replaceAll("[^A-Za-z0-9]", "");
        if (digits.length() <= 4) {
            return "XXXX-" + digits;
        }
        String last4 = digits.substring(digits.length() - 4);
        return "XXXX-XXXX-" + last4;
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "unknown";
        }
        String trimmed = email.trim();
        int at = trimmed.indexOf('@');
        if (at <= 0) {
            return trimmed.length() <= 2 ? "**" : trimmed.substring(0, 2) + "***";
        }
        String local = trimmed.substring(0, at);
        String domain = trimmed.substring(at + 1);
        String visible = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return visible + "***@" + domain.toLowerCase(Locale.ROOT);
    }

    public static String maskIpAddress(String ip) {
        if (ip == null || ip.isBlank()) {
            return "unknown";
        }
        String clean = ip.trim();
        if (clean.contains(".")) {
            String[] parts = clean.split("\\.");
            if (parts.length == 4) {
                return parts[0] + "." + parts[1] + ".xxx.xxx";
            }
        }
        if (clean.contains(":")) {
            return clean.length() > 8 ? clean.substring(0, 8) + ":xxxx" : clean;
        }
        return "xxx.xxx";
    }

    public static String maskReference(String reference) {
        if (reference == null || reference.isBlank()) {
            return "N/A";
        }
        String clean = reference.trim();
        return clean.length() <= 16 ? clean : clean.substring(0, 8) + "..." + clean.substring(clean.length() - 4);
    }

    public static String sanitizeError(Throwable error) {
        if (error == null) {
            return null;
        }
        String msg = error.getMessage();
        if (msg == null || msg.isBlank()) {
            return error.getClass().getSimpleName();
        }
        String sanitized = msg.replaceAll("(?i)(password|secret|token)=[^\\s,;]+", "$1=***");
        return sanitized.length() > 400 ? sanitized.substring(0, 400) + "..." : sanitized;
    }
}
