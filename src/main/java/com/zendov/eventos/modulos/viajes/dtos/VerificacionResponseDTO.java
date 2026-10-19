package com.zendov.eventos.modulos.viajes.dtos;

import java.util.UUID;

public record VerificacionResponseDTO(
        UUID participanteId,
        String nombres
) {
}
