package com.zendov.modulos.pagos.repositories;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.shared.enums.EstadoPagoEnum;

public interface CuentaCobroProjection {
    UUID getCuentaPagoId();
    UUID getParticipanteId();
    String getDocumento();
    String getNombreCompleto();
    String getCategoriaTarifa();
    String getCodigoMoneda();
    BigDecimal getMontoObjetivo();
    BigDecimal getTotalAbonado();
    BigDecimal getSaldoPendiente();
    EstadoPagoEnum getEstadoPago();
    LocalDateTime getFechaUltimoMovimiento();
}
