package com.zendov.modulos.scanner.dtos;

public record EscaneoSyncResultadoDTO(
                String idParticipante,
                boolean validado,
                Long timestampValidado,
                String mensaje) {
}
