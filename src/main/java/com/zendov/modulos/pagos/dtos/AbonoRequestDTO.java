package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.UUID;
import com.zendov.shared.enums.MetodoPagoEnum;

public record AbonoRequestDTO(
        UUID cuentaId,
        BigDecimal montoIngresado,
        String tipoMoneda,
        MetodoPagoEnum metodoPago,
        String entidadFinanciera,
        String numeroOperacion) {
}
