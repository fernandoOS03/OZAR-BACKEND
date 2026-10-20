package com.zendov.modulos.scanner.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public record RegistrarEscaneoResponseDTO(
                UUID escaneoId,
                UUID participanteId,
                String participanteNombreCompleto,
                String documentoIdentidad,
                UUID beneficioId,
                String beneficioNombre,
                Boolean yaEntregadoPreviamente,
                String mensaje,
                LocalDateTime fechaEscaneo,
                String staffNombre) {
}
