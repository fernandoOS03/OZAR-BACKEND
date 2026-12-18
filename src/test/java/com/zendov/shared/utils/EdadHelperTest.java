package com.zendov.shared.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class EdadHelperTest {

    @Test
    @DisplayName("Debe calcular edad exacta en años cumplidos")
    void testCalcularEdadExacta() {
        LocalDate nacimiento = LocalDate.of(2000, 5, 15);
        LocalDate referencia = LocalDate.of(2025, 5, 14); // 1 día antes del cumpleaños
        assertThat(EdadHelper.calcularEdad(nacimiento, referencia)).isEqualTo(24);

        referencia = LocalDate.of(2025, 5, 15); // Día del cumpleaños
        assertThat(EdadHelper.calcularEdad(nacimiento, referencia)).isEqualTo(25);

        referencia = LocalDate.of(2025, 5, 16); // 1 día después
        assertThat(EdadHelper.calcularEdad(nacimiento, referencia)).isEqualTo(25);
    }

    @Test
    @DisplayName("Debe manejar fecha nula o futura")
    void testFechaNulaOFutura() {
        assertThat(EdadHelper.calcularEdad(null, LocalDate.now())).isNull();

        LocalDate futura = LocalDate.now().plusYears(1);
        assertThat(EdadHelper.calcularEdad(futura, LocalDate.now())).isEqualTo(0);
    }

    @Test
    @DisplayName("Debe parsear múltiples formatos de fecha")
    void testParsearFormatos() {
        Optional<LocalDate> d1 = EdadHelper.parsearFecha("1995-10-20");
        assertThat(d1).contains(LocalDate.of(1995, 10, 20));

        Optional<LocalDate> d2 = EdadHelper.parsearFecha("20/10/1995");
        assertThat(d2).contains(LocalDate.of(1995, 10, 20));

        Optional<LocalDate> d3 = EdadHelper.parsearFecha("1995-10-20T05:30:00.000Z");
        assertThat(d3).contains(LocalDate.of(1995, 10, 20));

        Optional<LocalDate> d4 = EdadHelper.parsearFecha("invalid-date");
        assertThat(d4).isEmpty();
    }

    @Test
    @DisplayName("Debe buscar campo en respuestas dinámicas con case-insensitive y fallbacks")
    void testCalcularDesdeRespuestas() {
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("fecha_nacimiento", "2000-01-01");

        LocalDate referencia = LocalDate.of(2020, 1, 1);
        Integer edad = EdadHelper.calcularEdadDesdeRespuestas(respuestas, "fecha_nacimiento", referencia);
        assertThat(edad).isEqualTo(20);

        // Sin especificar campo específico, por fallback de llave común
        Integer edadFallback = EdadHelper.calcularEdadDesdeRespuestas(respuestas, null, referencia);
        assertThat(edadFallback).isEqualTo(20);

        // Llave en camelCase en respuestas
        Map<String, Object> camelRespuestas = new HashMap<>();
        camelRespuestas.put("fechaNacimiento", "1990-06-15");
        Integer edadCamel = EdadHelper.calcularEdadDesdeRespuestas(camelRespuestas, "fecha_nacimiento", LocalDate.of(2020, 6, 15));
        assertThat(edadCamel).isEqualTo(30);
    }
}
