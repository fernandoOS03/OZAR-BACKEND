package com.zendov.eventos.modulos.scanner.dtos;

public record ParticipanteSyncDTO(
        String idParticipante,
        String nombre,
        boolean beneficioEntregado,
        Long timestampEscaneo,
        String documento,
        String correo
) {
}
