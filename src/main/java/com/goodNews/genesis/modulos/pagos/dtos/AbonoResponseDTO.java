package com.goodNews.genesis.modulos.pagos.dtos;

import java.math.BigDecimal;

public record AbonoResponseDTO(
        String estado,
        BigDecimal montoActual,
        BigDecimal tarifaTotal,
        Double porcentaje
) {
}
