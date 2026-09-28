package com.goodNews.genesis.modulos.formularios.dtos;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record FormularioCampoBulkItemDTO(
        UUID id,

        @NotBlank(message = "La llave es obligatoria")
        String llave,

        @NotBlank(message = "La etiqueta es obligatoria")
        String etiqueta,

        @NotNull(message = "El tipo de campo es obligatorio")
        TipoCampoEnum tipo,

        @NotNull(message = "Debe especificar si el campo es requerido")
        Boolean requerido,

        List<String> opciones,

        Integer orden,

        JsonNode reglasValidacion
) {
}
