package com.zendov.eventos.modulos.scanner.dtos;

import java.util.List;

public record SyncDownloadResponseDTO(
        List<ParticipanteSyncDTO> participantes,
        int totalEscaneados,
        long timestampServidor
) {
}
