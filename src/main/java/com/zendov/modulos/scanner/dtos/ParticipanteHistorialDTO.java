package com.zendov.modulos.scanner.dtos;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ParticipanteHistorialDTO(
                UUID id,
                String nombres,
                String apellidos,
                String documentoIdentidad,
                String email,
                String codigoViaje,
                String estadoGeneral,
                @JsonProperty("beneficios_estado") List<BeneficioEstadoDTO> beneficiosEstado) {
}
