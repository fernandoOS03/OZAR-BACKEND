package com.zendov.modulos.pagos.dtos;

import com.zendov.shared.enums.EstadoPagoEnum;
import java.math.BigDecimal;

public record AbonoResponseDTO(
                EstadoPagoEnum estado,
                BigDecimal montoActual,
                BigDecimal tarifaTotal,
                Double porcentaje) {
}
