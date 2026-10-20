package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

public record BeneficioResponseDTO(
                UUID id,
                String nombre,
                Integer orden,
                Boolean estado,
                UUID eventoId,
                String eventoNombre) {
}
