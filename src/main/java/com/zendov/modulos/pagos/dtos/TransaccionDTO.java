package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.pagos.entities.TransaccionEntity;

public record TransaccionDTO(
        UUID id,
        BigDecimal monto,
        String codigoMoneda,
        String tipo,
        String metodoPago,
        String entidadFinanciera,
        String numeroOperacion,
        String notas,
        LocalDateTime fechaRegistro) {

    public TransaccionDTO(TransaccionEntity entity) {
        this(entity.getId(), entity.getMonto(), entity.getCodigoMoneda(),
                entity.getTipo() != null ? entity.getTipo().name() : null,
                entity.getMetodoPago() != null ? entity.getMetodoPago().name() : null,
                entity.getEntidadFinanciera(), entity.getNumeroOperacion(), entity.getNotas(),
                entity.getFechaRegistro());
    }
}
