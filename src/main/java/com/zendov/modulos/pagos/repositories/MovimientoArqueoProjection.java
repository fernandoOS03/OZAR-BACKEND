package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.shared.enums.MetodoPagoEnum;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public interface MovimientoArqueoProjection {
    UUID getTransaccionId();
    LocalDateTime getFechaRegistro();
    TipoTransaccionEnum getTipo();
    EstadoTransaccionEnum getEstado();
    BigDecimal getMonto();
    String getCodigoMoneda();
    UUID getCanalPagoId();
    String getNombreCanalPago();
    MetodoPagoEnum getMetodoPago();
    String getNumeroOperacion();
    String getNotas();
    UUID getRegistradoPor();
    UUID getParticipanteId();
    String getParticipanteNombreCompleto();
    String getParticipanteDocumento();
}
