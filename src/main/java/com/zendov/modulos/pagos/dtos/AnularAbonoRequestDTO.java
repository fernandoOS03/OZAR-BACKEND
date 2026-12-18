package com.zendov.modulos.pagos.dtos;

import jakarta.validation.constraints.NotBlank;

public record AnularAbonoRequestDTO(
        @NotBlank(message = "El motivo de anulación es obligatorio")
        String motivo
) {
}
