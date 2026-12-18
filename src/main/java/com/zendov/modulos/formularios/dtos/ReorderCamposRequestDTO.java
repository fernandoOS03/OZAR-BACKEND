package com.zendov.modulos.formularios.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * DTO tipado para el reordenamiento de campos del formulario dinámico.
 */
public record ReorderCamposRequestDTO(
        @NotNull(message = "La lista de IDs es obligatoria")
        List<@NotBlank(message = "Cada ID de campo debe ser no vacío") String> ids
) {}
