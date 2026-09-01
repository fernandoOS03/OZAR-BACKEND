package com.goodNews.genesis.modulos.scanner.dtos;

import java.util.UUID;

public record StaffResponseDTO(
        UUID staffId,
        String nombreCompleto,
        String documentoIdentidad,
        String pinPlano,
        Boolean estadoActivo,
        UUID eventoId,
        String eventoNombre
) {
}
