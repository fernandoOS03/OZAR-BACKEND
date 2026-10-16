package com.goodNews.genesis.modulos.scanner.dtos;

import java.util.List;

public record SyncUploadResponseDTO(
        int confirmados,
        int rechazados,
        List<EscaneoSyncResultadoDTO> resultados
) {
}
