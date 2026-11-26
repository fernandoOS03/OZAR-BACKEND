package com.zendov.modulos.eventos.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.core.exceptions.BadRequestException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Iterator;
import java.util.Optional;

public final class FormConfigFechaHelper {

    private FormConfigFechaHelper() {
    }

    public static JsonNode unwrapConfig(JsonNode config) {
        if (config != null && config.isObject() && config.hasNonNull("config") && config.get("config").isObject()) {
            return config.get("config");
        }
        return config;
    }

    public static void validarFechasEnFormConfig(JsonNode config) {
        JsonNode root = unwrapConfig(config);
        if (root == null || !root.isObject() || !root.hasNonNull("eventMetadata")) {
            return;
        }
        JsonNode meta = root.get("eventMetadata");
        if (!meta.isObject()) {
            throw new BadRequestException("El campo eventMetadata debe ser un objeto JSON válido.");
        }

        LocalDate fechaInicio = parsearFechaValidada(meta, "fechaInicio");
        LocalDate fechaFin = parsearFechaValidada(meta, "fechaFin");

        if (fechaInicio != null && fechaFin != null && fechaFin.isBefore(fechaInicio)) {
            throw new BadRequestException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    public static Optional<LocalDate> extraerFechaInicio(JsonNode formConfig) {
        return extraerFechaMetadata(formConfig, "fechaInicio");
    }

    public static Optional<LocalDate> extraerFechaFin(JsonNode formConfig) {
        return extraerFechaMetadata(formConfig, "fechaFin");
    }

    public static String extraerFechaTextoEvento(JsonNode formConfig) {
        JsonNode root = unwrapConfig(formConfig);
        if (root == null || !root.isObject()) {
            return "";
        }

        if (root.hasNonNull("eventMetadata") && root.get("eventMetadata").isObject()) {
            JsonNode meta = root.get("eventMetadata");
            String inicio = textoNoVacio(meta.get("fechaInicio"));
            String fin = textoNoVacio(meta.get("fechaFin"));
            if (inicio != null && fin != null) {
                return inicio + " - " + fin;
            }
            if (inicio != null) {
                return inicio;
            }
            if (fin != null) {
                return fin;
            }
        }

        if (root.hasNonNull("stages") && root.get("stages").isObject()) {
            JsonNode stagesNode = root.get("stages");
            if (stagesNode.hasNonNull("elements")) {
                JsonNode elementsNode = stagesNode.get("elements");
                if (elementsNode.isObject() || elementsNode.isArray()) {
                    Iterator<JsonNode> elementsIt = elementsNode.elements();
                    while (elementsIt.hasNext()) {
                        JsonNode el = elementsIt.next();
                        if (el != null && el.isObject() && !el.path("hidden").asBoolean(false)
                                && "event-date".equals(textoNoVacio(el.get("type")))) {
                            String texto = extraerTextoDeElementoFecha(el);
                            if (texto != null) {
                                return texto;
                            }
                        }
                    }
                }
            }
        }

        return "";
    }

    private static String extraerTextoDeElementoFecha(JsonNode el) {
        if (el.hasNonNull("properties") && el.get("properties").isObject()) {
            JsonNode props = el.get("properties");
            String text = textoNoVacio(props.get("text"));
            if (text != null) {
                return text;
            }
            String content = textoNoVacio(props.get("content"));
            if (content != null) {
                return content;
            }
        }
        return textoNoVacio(el.get("content"));
    }

    private static Optional<LocalDate> extraerFechaMetadata(JsonNode formConfig, String fieldName) {
        JsonNode root = unwrapConfig(formConfig);
        if (root == null || !root.isObject() || !root.hasNonNull("eventMetadata")) {
            return Optional.empty();
        }
        JsonNode meta = root.get("eventMetadata");
        if (!meta.isObject() || !meta.hasNonNull(fieldName)) {
            return Optional.empty();
        }
        JsonNode valueNode = meta.get(fieldName);
        if (!valueNode.isTextual()) {
            return Optional.empty();
        }
        String raw = valueNode.asText().trim();
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(raw));
        } catch (DateTimeParseException ex) {
            return Optional.empty();
        }
    }

    private static LocalDate parsearFechaValidada(JsonNode meta, String fieldName) {
        if (!meta.hasNonNull(fieldName)) {
            return null;
        }
        JsonNode valueNode = meta.get(fieldName);
        if (!valueNode.isTextual()) {
            throw new BadRequestException("El campo '" + fieldName + "' debe ser una fecha ISO válida (YYYY-MM-DD).");
        }
        String raw = valueNode.asText().trim();
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("Formato de fecha inválido para '" + fieldName + "': se esperaba YYYY-MM-DD.");
        }
    }

    private static String textoNoVacio(JsonNode node) {
        if (node == null || node.isNull() || !node.isTextual()) {
            return null;
        }
        String trimmed = node.asText().trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
