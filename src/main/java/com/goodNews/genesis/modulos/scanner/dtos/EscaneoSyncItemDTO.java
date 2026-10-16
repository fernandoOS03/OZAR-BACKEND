package com.goodNews.genesis.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record EscaneoSyncItemDTO(
        @NotBlank(message = "El ID o documento del participante es obligatorio")
        String idParticipante,

        @NotNull(message = "El timestamp del escaneo es obligatorio")
        Long timestampEscaneo,

        UUID beneficioId,
        String staffId,
        String deviceId
) {
}
