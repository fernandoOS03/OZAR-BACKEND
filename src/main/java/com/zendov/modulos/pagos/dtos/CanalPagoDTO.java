package com.zendov.modulos.pagos.dtos;

import com.zendov.modulos.pagos.enums.TipoMetodoPago;

import java.time.LocalDateTime;
import java.util.UUID;

public record CanalPagoDTO(
        UUID id,
        TipoMetodoPago tipo,
        String nombre,
        boolean activo,
        boolean esDefault,
        LocalDateTime updatedAt
) {
}
