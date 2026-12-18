package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

public record BeneficioEstadoSyncDTO(
                UUID beneficioId,
                String nombre,
                Integer orden,
                boolean entregado,
                Long timestampEscaneo,
                String staffId,
                String staffNombre,
                String deviceId) {
}
