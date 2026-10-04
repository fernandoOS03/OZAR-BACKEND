package com.goodNews.genesis.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.UUID;

public record AbonoRequestDTO(
        UUID cuentaId,
        BigDecimal montoIngresado,
        String tipoMoneda,
        com.goodNews.genesis.shared.enums.MetodoPagoEnum metodoPago,
        String entidadFinanciera,
        String numeroOperacion
) {
}
