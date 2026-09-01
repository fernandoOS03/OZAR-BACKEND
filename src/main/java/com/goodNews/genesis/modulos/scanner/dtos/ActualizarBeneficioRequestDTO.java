package com.goodNews.genesis.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ActualizarBeneficioRequestDTO(
        @NotBlank(message = "El nombre del beneficio es obligatorio")
        String nombre,

        @NotNull(message = "El orden es obligatorio")
        Integer orden,

        Boolean estado
) {
}
