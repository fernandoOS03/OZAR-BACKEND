package com.goodNews.genesis.modulos.scanner.dtos;

import java.util.List;

public record SyncDownloadResponseDTO(
        List<ParticipanteSyncDTO> participantes,
        int totalEscaneados,
        long timestampServidor
) {
}
