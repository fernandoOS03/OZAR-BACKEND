package com.goodNews.genesis.modulos.scanner.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record SyncUploadRequestDTO(
        @NotEmpty(message = "La lista de escaneos no puede estar vacia")
        List<@Valid EscaneoSyncItemDTO> escaneos,

        String deviceId
) {
}
