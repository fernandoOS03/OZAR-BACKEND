package com.zendov.modulos.scanner.dtos;

import java.util.List;

public record ParticipanteSyncDTO(
                String idParticipante,
                String nombre,
                boolean beneficioEntregado,
                Long timestampEscaneo,
                String documento,
                String correo,
                List<BeneficioEstadoDTO> beneficiosEstado) {
}
