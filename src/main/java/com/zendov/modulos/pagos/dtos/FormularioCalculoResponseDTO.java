package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record FormularioCalculoResponseDTO(
                UUID cuentaPagoId,
                UUID participanteId,
                BigDecimal precioBase,
                BigDecimal precioFinal,
                BigDecimal totalDescuento,
                String moneda,
                String estadoPago,
                List<String> reglasAplicadas) {
}
