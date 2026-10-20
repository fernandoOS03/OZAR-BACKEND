package com.zendov.modulos.scanner.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SyncUploadRequestDTO(
        @NotEmpty(message = "La lista de escaneos no puede estar vacia")
        @Size(max = 500, message = "La lista de escaneos no puede superar los 500 elementos por lote")
        List<@Valid EscaneoSyncItemDTO> escaneos,

        String deviceId) {
}
