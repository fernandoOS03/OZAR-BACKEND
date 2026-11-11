package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;

public record TransaccionDTO(
        UUID id,
        BigDecimal monto,
        String codigoMoneda,
        String tipo,
        EstadoTransaccionEnum estado,
        String metodoPago,
        String entidadFinanciera,
        String numeroOperacion,
        String notas,
        LocalDateTime fechaRegistro,
        UUID canalPagoId,
        String canalNombre,
        String canalPagoNombre,
        String canalTipo) {

    public TransaccionDTO(TransaccionEntity entity) {
        this(entity.getId(), entity.getMonto(), entity.getCodigoMoneda(),
                entity.getTipo() != null ? entity.getTipo().name() : null,
                entity.getEstado(),
                entity.getMetodoPago() != null ? entity.getMetodoPago().name() : null,
                entity.getEntidadFinanciera(), entity.getNumeroOperacion(), entity.getNotas(),
                entity.getFechaRegistro(),
                entity.getCanalPago() != null ? entity.getCanalPago().getId() : null,
                entity.getCanalPago() != null ? entity.getCanalPago().getNombre() : null,
                entity.getCanalPago() != null ? entity.getCanalPago().getNombre() : null,
                entity.getCanalPago() != null ? entity.getCanalPago().getTipo().name() : null);
    }
}
