package com.zendov.modulos.scanner.dtos;

public record ParticipanteSyncDTO(
                String idParticipante,
                String nombre,
                boolean beneficioEntregado,
                Long timestampEscaneo,
                String documento,
                String correo) {
}
