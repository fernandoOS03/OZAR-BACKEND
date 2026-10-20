package com.zendov.modulos.formularios.dtos;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@JsonIgnoreProperties(ignoreUnknown = true)
public record FormularioCampoBulkItemDTO(
        String id,

        @NotBlank(message = "La llave es obligatoria")
        @Pattern(regexp = "^[a-zA-Z0-9_]{1,50}$", message = "La llave debe contener entre 1 y 50 caracteres alfanuméricos o guión bajo")
        String llave,

        @NotBlank(message = "La etiqueta es obligatoria") String etiqueta,

        @NotNull(message = "El tipo de campo es obligatorio") TipoCampoEnum tipo,

        @NotNull(message = "Debe especificar si el campo es requerido") Boolean requerido,

        JsonNode opciones,

        Integer orden,

        Boolean esEsencial,

        JsonNode reglasValidacion) {
    public FormularioCampoBulkItemDTO(
            Object id,
            String llave,
            String etiqueta,
            TipoCampoEnum tipo,
            Boolean requerido,
            Object opciones,
            Integer orden,
            JsonNode reglasValidacion) {
        this(
                id == null ? null : id.toString(),
                llave,
                etiqueta,
                tipo,
                requerido,
                convertirOpcionesAJsonNode(opciones),
                orden,
                false,
                reglasValidacion);
    }

    public UUID getUuid() {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(id.trim());
        } catch (IllegalArgumentException e) {
            // ID temporal generado por frontend (p. ej. "q_1791052794888_19")
            return null;
        }
    }

    public boolean esIdTemporal() {
        return id != null && !id.isBlank() && getUuid() == null;
    }

    private static JsonNode convertirOpcionesAJsonNode(Object opciones) {
        if (opciones == null)
            return null;
        if (opciones instanceof JsonNode jn)
            return jn;
        ObjectMapper mapper = new ObjectMapper();
        return mapper.valueToTree(opciones);
    }
}
