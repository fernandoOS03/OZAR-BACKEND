package com.zendov.shared.utils;

import java.security.SecureRandom;

/**
 * Generador agnóstico de códigos alfanuméricos de acreditación / credenciales.
 * Utiliza un alfabeto de 32 símbolos sin caracteres ambiguos (0/O/1/I eliminados)
 * con 10 caracteres de longitud (~50 bits de entropía).
 */
public final class CredentialCodeGenerator {

    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private CredentialCodeGenerator() {
        // Utility class
    }

    public static String generar() {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return sb.toString();
    }
}
