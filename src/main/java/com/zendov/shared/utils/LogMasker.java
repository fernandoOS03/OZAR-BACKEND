package com.zendov.shared.utils;

public final class LogMasker {

    private LogMasker() {
        // Clase utilitaria estática
    }

    /**
     * Enmascara un número de documento protegiendo PII.
     * Ej: "71234567" -> "****4567"
     * Si longitud <= 4 caracteres -> "****"
     */
    public static String maskDocument(String doc) {
        if (doc == null || doc.isBlank()) {
            return "";
        }
        String trimmed = doc.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "****" + trimmed.substring(trimmed.length() - 4);
    }

    /**
     * Enmascara un correo electrónico protegiendo PII.
     * Ej: "juan.perez@mail.com" -> "ju***@mail.com"
     * Ej: "ab@mail.com" -> "a***@mail.com"
     */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "";
        }
        String trimmed = email.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0) {
            return "***";
        }

        String localPart = trimmed.substring(0, atIndex);
        String domain = trimmed.substring(atIndex + 1);

        if (localPart.length() <= 2) {
            return localPart.substring(0, 1) + "***@" + domain;
        }

        return localPart.substring(0, 2) + "***@" + domain;
    }
}
