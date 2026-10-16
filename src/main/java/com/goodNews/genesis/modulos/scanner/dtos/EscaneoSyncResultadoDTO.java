package com.goodNews.genesis.modulos.scanner.dtos;

public record EscaneoSyncResultadoDTO(
        String idParticipante,
        boolean validado,
        Long timestampValidado,
        String mensaje
) {
}
