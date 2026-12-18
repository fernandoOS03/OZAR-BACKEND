package com.zendov.modulos.scanner.dtos;

import java.util.Collections;
import java.util.List;

public record ParticipanteSyncDTO(
                String idParticipante,
                String nombre,
                boolean beneficioEntregado,
                Long timestampEscaneo,
                String documento,
                String correo,
                List<BeneficioEstadoSyncDTO> beneficiosEstado,
                boolean eliminado) {

        public ParticipanteSyncDTO(
                        String idParticipante,
                        String nombre,
                        boolean beneficioEntregado,
                        Long timestampEscaneo,
                        String documento,
                        String correo) {
                this(
                                idParticipante,
                                nombre,
                                beneficioEntregado,
                                timestampEscaneo,
                                documento,
                                correo,
                                Collections.emptyList(),
                                false);
        }
}
