package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import com.zendov.shared.enums.EstadoPagoEnum;

public record CuentaCobroResumenDTO(
        UUID cuentaPagoId,
        UUID participanteId,
        String documento,
        String nombreCompleto,
        String categoriaTarifa,
        String codigoMoneda,
        BigDecimal montoObjetivo,
        BigDecimal totalAbonado,
        BigDecimal saldoPendiente,
        EstadoPagoEnum estadoPago,
        LocalDateTime fechaUltimoMovimiento,
        Map<String, BigDecimal> preciosDisponibles) {

    public CuentaCobroResumenDTO(
            UUID cuentaPagoId,
            UUID participanteId,
            String documento,
            String nombreCompleto,
            String categoriaTarifa,
            String codigoMoneda,
            BigDecimal montoObjetivo,
            BigDecimal totalAbonado,
            BigDecimal saldoPendiente,
            EstadoPagoEnum estadoPago,
            LocalDateTime fechaUltimoMovimiento) {
        this(cuentaPagoId, participanteId, documento, nombreCompleto, categoriaTarifa,
                codigoMoneda, montoObjetivo, totalAbonado, saldoPendiente, estadoPago,
                fechaUltimoMovimiento, null);
    }
}
