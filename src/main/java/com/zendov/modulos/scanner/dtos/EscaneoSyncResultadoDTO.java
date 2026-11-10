package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

public record EscaneoSyncResultadoDTO(
                String idParticipante,
                UUID beneficioId,
                boolean validado,
                Long timestampValidado,
                String mensaje) {
}
