package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

public record StaffResponseDTO(
                UUID staffId,
                String nombreCompleto,
                String documentoIdentidad,
                Boolean estadoActivo,
                UUID eventoId,
                String eventoNombre) {
}
