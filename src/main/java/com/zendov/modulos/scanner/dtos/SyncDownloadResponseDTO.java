package com.zendov.modulos.scanner.dtos;

import java.util.List;

public record SyncDownloadResponseDTO(
                List<ParticipanteSyncDTO> participantes,
                int totalEscaneados,
                long timestampServidor,
                String eventoId,
                List<BeneficioResponseDTO> beneficios,
                boolean delta) {
}
