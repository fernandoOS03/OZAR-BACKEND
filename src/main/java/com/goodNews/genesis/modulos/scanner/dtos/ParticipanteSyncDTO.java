package com.goodNews.genesis.modulos.scanner.dtos;

public record ParticipanteSyncDTO(
        String idParticipante,
        String nombre,
        boolean beneficioEntregado,
        Long timestampEscaneo,
        String documento,
        String correo
) {
}
