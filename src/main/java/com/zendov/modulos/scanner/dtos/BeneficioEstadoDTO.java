package com.zendov.modulos.scanner.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public record BeneficioEstadoDTO(
                UUID beneficioId,
                String nombre,
                Integer orden,
                Boolean entregado,
                LocalDateTime fechaEscaneo,
                Long timestampEscaneo,
                UUID staffId,
                String staffNombre,
                String deviceId) {
}
