package com.zendov.shared.utils;

import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Optional;

/**
 * Helper utilitario para cálculo de edad a partir de fechas de nacimiento.
 * Fuente única de verdad para lógica de edad en Pagos (tarifas), Grupos y Hoteles.
 */
public final class EdadHelper {

    private static final DateTimeFormatter[] DATE_FORMATTERS = new DateTimeFormatter[] {
            DateTimeFormatter.ISO_LOCAL_DATE, // yyyy-MM-dd
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy")
    };

    private EdadHelper() {
        // Utility class
    }

    /**
     * Calcula la edad en años completos cumplidos respecto a una fecha de referencia.
     *
     * @param fechaNacimiento  Fecha de nacimiento
     * @param fechaReferencia  Fecha de corte (si es null, usa LocalDate.now())
     * @return Edad en años, o null si la fecha de nacimiento es nula
     */
    public static Integer calcularEdad(LocalDate fechaNacimiento, LocalDate fechaReferencia) {
        if (fechaNacimiento == null) {
            return null;
        }
        LocalDate referencia = fechaReferencia != null ? fechaReferencia : LocalDate.now();
        if (fechaNacimiento.isAfter(referencia)) {
            return 0;
        }
        return Period.between(fechaNacimiento, referencia).getYears();
    }

    /**
     * Parsea un valor arbitrario (String, LocalDate, etc.) a LocalDate.
     */
    public static Optional<LocalDate> parsearFecha(Object fechaRaw) {
        if (fechaRaw == null) {
            return Optional.empty();
        }

        if (fechaRaw instanceof LocalDate ld) {
            return Optional.of(ld);
        }

        if (fechaRaw instanceof java.time.LocalDateTime ldt) {
            return Optional.of(ldt.toLocalDate());
        }

        String str = fechaRaw.toString().trim();
        if (str.isEmpty()) {
            return Optional.empty();
        }

        // Si viene con timestamp ISO (ej: 2000-05-15T00:00:00.000Z o con espacio)
        if (str.contains("T")) {
            str = str.substring(0, str.indexOf('T')).trim();
        } else if (str.contains(" ")) {
            str = str.substring(0, str.indexOf(' ')).trim();
        }

        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try {
                return Optional.of(LocalDate.parse(str, formatter));
            } catch (DateTimeParseException ignored) {
                // Intentar con el siguiente formateador
            }
        }

        return Optional.empty();
    }

    /**
     * Calcula la edad en años a partir de un valor raw de fecha.
     */
    public static Integer calcularEdadDesdeRaw(Object fechaRaw, LocalDate fechaReferencia) {
        return parsearFecha(fechaRaw)
                .map(fn -> calcularEdad(fn, fechaReferencia))
                .orElse(null);
    }

    /**
     * Busca la fecha de nacimiento en el mapa de respuestas dinámicas y calcula la edad.
     * Soporta coincidencia exacta del nombre del campo y búsqueda por llaves comunes.
     */
    public static Integer calcularEdadDesdeRespuestas(Map<String, Object> respuestas, String campoEspecifico, LocalDate fechaReferencia) {
        if (respuestas == null || respuestas.isEmpty()) {
            return null;
        }

        Object valor = null;
        if (campoEspecifico != null && !campoEspecifico.isBlank()) {
            valor = respuestas.get(campoEspecifico);
            if (valor == null) {
                for (Map.Entry<String, Object> entry : respuestas.entrySet()) {
                    if (entry.getKey().equalsIgnoreCase(campoEspecifico)) {
                        valor = entry.getValue();
                        break;
                    }
                }
            }
        }

        // Búsqueda inteligente de fallback si no se encontró con el campo específico
        if (valor == null) {
            String[] llavesComunes = new String[] {
                    "fecha_nacimiento", "fechaNacimiento", "fechanacimiento",
                    "birthdate", "birthDate", "f_nacimiento"
            };
            for (String k : llavesComunes) {
                for (Map.Entry<String, Object> entry : respuestas.entrySet()) {
                    if (entry.getKey().equalsIgnoreCase(k)) {
                        valor = entry.getValue();
                        break;
                    }
                }
                if (valor != null) break;
            }
        }

        if (valor == null) {
            return null;
        }

        return calcularEdadDesdeRaw(valor, fechaReferencia);
    }
}
