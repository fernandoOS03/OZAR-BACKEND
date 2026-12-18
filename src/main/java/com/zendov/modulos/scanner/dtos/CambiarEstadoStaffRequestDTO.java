package com.zendov.modulos.scanner.dtos;

import jakarta.validation.constraints.NotNull;

public record CambiarEstadoStaffRequestDTO(
        @NotNull Boolean activo) {
}
