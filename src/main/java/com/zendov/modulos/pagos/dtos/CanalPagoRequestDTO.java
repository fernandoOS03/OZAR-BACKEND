package com.zendov.modulos.pagos.dtos;

import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CanalPagoRequestDTO(
        @NotNull(message = "El tipo de método de pago es obligatorio")
        TipoMetodoPago tipo,

        @NotBlank(message = "El nombre del canal es obligatorio")
        @Size(max = 150, message = "El nombre no puede exceder 150 caracteres")
        String nombre,

        boolean activo
) {
}
