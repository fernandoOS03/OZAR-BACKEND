package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record FormularioSubmissionDTO(
                UUID participanteId,
                Map<String, Object> respuestas,
                BigDecimal precioEstimadoFrontend) {
}
