package com.goodNews.genesis.modulos.scanner.dtos;

import java.util.UUID;
import jakarta.validation.constraints.NotNull;

public record RegistrarEscaneoRequestDTO(
        @NotNull(message = "El ID del beneficio es obligatorio")
        UUID beneficioId,

        String documentoIdentidad,
        String codigoViaje,
        UUID participanteId
) {
}
