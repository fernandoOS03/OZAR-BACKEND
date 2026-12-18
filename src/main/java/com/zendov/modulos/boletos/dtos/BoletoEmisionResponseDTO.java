package com.zendov.modulos.boletos.dtos;

import java.util.UUID;

public record BoletoEmisionResponseDTO(
        String mensaje,
        UUID participanteId
) {}
