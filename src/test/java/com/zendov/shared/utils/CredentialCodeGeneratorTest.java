package com.zendov.shared.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CredentialCodeGeneratorTest {

    private static final String ALLOWED_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    @Test
    @DisplayName("Genera código de exactamente 10 caracteres alfanuméricos")
    void generar_longitud10Caracteres() {
        String codigo = CredentialCodeGenerator.generar();
        assertNotNull(codigo);
        assertEquals(10, codigo.length());
    }

    @Test
    @DisplayName("No contiene caracteres ambiguos (0, O, 1, I)")
    void generar_sinCaracteresAmbiguos() {
        for (int i = 0; i < 200; i++) {
            String codigo = CredentialCodeGenerator.generar();
            assertFalse(codigo.contains("0"));
            assertFalse(codigo.contains("O"));
            assertFalse(codigo.contains("1"));
            assertFalse(codigo.contains("I"));

            for (char c : codigo.toCharArray()) {
                assertTrue(ALLOWED_CHARS.indexOf(c) >= 0,
                        "Carácter " + c + " fuera del alfabeto permitido");
            }
        }
    }

    @Test
    @DisplayName("Genera códigos con suficiente entropía y unicidad")
    void generar_unicidadBasica() {
        Set<String> codigos = new HashSet<>();
        int total = 500;
        for (int i = 0; i < total; i++) {
            codigos.add(CredentialCodeGenerator.generar());
        }
        assertEquals(total, codigos.size());
    }
}
