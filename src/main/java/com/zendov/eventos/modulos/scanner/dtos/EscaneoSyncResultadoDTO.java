package com.zendov.eventos.modulos.scanner.dtos;

public record EscaneoSyncResultadoDTO(
        String idParticipante,
        boolean validado,
        Long timestampValidado,
        String mensaje
) {
}
