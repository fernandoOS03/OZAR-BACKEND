package com.zendov.shared.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LogMaskerTest {

    @Test
    @DisplayName("maskDocument enmascara documentos válidos conservando solo los últimos 4 dígitos")
    void testMaskDocument_Valid() {
        assertEquals("****4567", LogMasker.maskDocument("71234567"));
        assertEquals("****6789", LogMasker.maskDocument("123456789"));
        assertEquals("****9999", LogMasker.maskDocument("ABC-1234-9999"));
    }

    @Test
    @DisplayName("maskDocument maneja entradas cortas, nulas y en blanco con tolerancia a fallos")
    void testMaskDocument_EdgeCases() {
        assertEquals("****", LogMasker.maskDocument("1234"));
        assertEquals("****", LogMasker.maskDocument("123"));
        assertEquals("****", LogMasker.maskDocument("1"));
        assertEquals("", LogMasker.maskDocument(null));
        assertEquals("", LogMasker.maskDocument(""));
        assertEquals("", LogMasker.maskDocument("   "));
    }

    @Test
    @DisplayName("maskEmail enmascara emails válidos conservando los primeros caracteres del usuario")
    void testMaskEmail_Valid() {
        assertEquals("ju***@mail.com", LogMasker.maskEmail("juan.perez@mail.com"));
        assertEquals("ad***@zendov.com", LogMasker.maskEmail("admin@zendov.com"));
        assertEquals("te***@empresa.org.pe", LogMasker.maskEmail("test.user@empresa.org.pe"));
    }

    @Test
    @DisplayName("maskEmail maneja usuarios cortos, cadenas sin @, nulas y en blanco")
    void testMaskEmail_EdgeCases() {
        assertEquals("a***@mail.com", LogMasker.maskEmail("ab@mail.com"));
        assertEquals("a***@mail.com", LogMasker.maskEmail("a@mail.com"));
        assertEquals("***", LogMasker.maskEmail("invalid-email"));
        assertEquals("", LogMasker.maskEmail(null));
        assertEquals("", LogMasker.maskEmail(""));
        assertEquals("", LogMasker.maskEmail("   "));
    }
}
