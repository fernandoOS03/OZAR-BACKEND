package com.goodNews.genesis.modulos.formularios.dtos;

import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;

import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record FormularioCampoRequestDTO(
                @NotBlank(message = "La llave es obligatoria") String llave,

                @NotBlank(message = "La etiqueta es obligatoria") String etiqueta,

                @NotNull(message = "El tipo de campo es obligatorio") TipoCampoEnum tipo,

                @NotNull(message = "Debe especificar si el campo es requerido") Boolean requerido,

                List<String> opciones,

                @NotNull(message = "El orden es obligatorio") Integer orden,

                JsonNode reglasValidacion) {
}
