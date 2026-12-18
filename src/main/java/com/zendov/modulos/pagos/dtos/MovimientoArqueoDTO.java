package com.zendov.modulos.pagos.dtos;

import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.shared.enums.MetodoPagoEnum;

import com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record MovimientoArqueoDTO(
        UUID transaccionId,
        LocalDateTime fechaRegistro,
        TipoTransaccionEnum tipo,
        EstadoTransaccionEnum estado,
        BigDecimal monto,
        String codigoMoneda,
        UUID canalPagoId,
        String nombreCanalPago,
        MetodoPagoEnum metodoPago,
        String numeroOperacion,
        String notas,
        UUID registradoPor,
        UUID participanteId,
        String participanteNombreCompleto,
        String participanteDocumento
) {
    public MovimientoArqueoDTO(MovimientoArqueoProjection p) {
        this(
                p.getTransaccionId(),
                p.getFechaRegistro(),
                p.getTipo(),
                p.getEstado(),
                p.getMonto(),
                p.getCodigoMoneda(),
                p.getCanalPagoId(),
                p.getNombreCanalPago(),
                p.getMetodoPago(),
                p.getNumeroOperacion(),
                p.getNotas(),
                p.getRegistradoPor(),
                p.getParticipanteId(),
                p.getParticipanteNombreCompleto(),
                p.getParticipanteDocumento()
        );
    }
    public MovimientoArqueoDTO(TransaccionEntity t) {
        this(
                t.getId(),
                t.getFechaRegistro(),
                t.getTipo(),
                t.getEstado(),
                t.getMonto(),
                t.getCodigoMoneda(),
                t.getCanalPago() != null ? t.getCanalPago().getId() : null,
                t.getCanalPago() != null ? t.getCanalPago().getNombre() : null,
                t.getMetodoPago(),
                t.getNumeroOperacion(),
                t.getNotas(),
                t.getRegistradoPor(),
                (t.getAccountPay() != null && t.getAccountPay().getParticipante() != null)
                        ? t.getAccountPay().getParticipante().getId()
                        : null,
                (t.getAccountPay() != null && t.getAccountPay().getParticipante() != null)
                        ? t.getAccountPay().getParticipante().getNombreCompleto()
                        : null,
                (t.getAccountPay() != null && t.getAccountPay().getParticipante() != null)
                        ? t.getAccountPay().getParticipante().getNroDocumento()
                        : null
        );
    }
}
