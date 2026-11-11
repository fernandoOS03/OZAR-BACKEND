package com.zendov.modulos.participantes.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CodigoViajeGeneratorTest {

    private static final String ALLOWED_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    @Test
    @DisplayName("C-03: Genera código de exactamente 10 caracteres alfanuméricos")
    void testGenerar_Longitud10Caracteres() {
        String codigo = CodigoViajeGenerator.generar();
        assertNotNull(codigo);
        assertEquals(10, codigo.length());
    }

    @Test
    @DisplayName("C-03: No contiene caracteres ambiguos (0, O, 1, I)")
    void testGenerar_SinCaracteresAmbiguos() {
        for (int i = 0; i < 200; i++) {
            String codigo = CodigoViajeGenerator.generar();
            assertFalse(codigo.contains("0"), "No debe contener el dígito 0");
            assertFalse(codigo.contains("O"), "No debe contener la letra O");
            assertFalse(codigo.contains("1"), "No debe contener el dígito 1");
            assertFalse(codigo.contains("I"), "No debe contener la letra I");

            for (char c : codigo.toCharArray()) {
                assertTrue(ALLOWED_CHARS.indexOf(c) >= 0,
                        "Carácter " + c + " no pertenece al alfabeto permitido: " + ALLOWED_CHARS);
            }
        }
    }

    @Test
    @DisplayName("C-03: Genera códigos con suficiente entropía y unicidad")
    void testGenerar_UnicidadBasica() {
        Set<String> codigos = new HashSet<>();
        int total = 500;
        for (int i = 0; i < total; i++) {
            codigos.add(CodigoViajeGenerator.generar());
        }
        assertEquals(total, codigos.size(), "Todos los 500 códigos generados deben ser únicos");
    }
}
