package com.zendov.modulos.scanner.dtos;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

public record SyncDownloadResponseDTO(
                List<ParticipanteSyncDTO> participantes,
                int totalEscaneados,
                long timestampServidor,
                UUID eventoId,
                List<BeneficioResponseDTO> beneficios,
                boolean delta,
                int page,
                int size,
                boolean hasMore) {

        public SyncDownloadResponseDTO(
                        List<ParticipanteSyncDTO> participantes,
                        int totalEscaneados,
                        long timestampServidor) {
                this(
                                participantes,
                                totalEscaneados,
                                timestampServidor,
                                null,
                                Collections.emptyList(),
                                false,
                                0,
                                participantes != null ? participantes.size() : 0,
                                false);
        }
}
