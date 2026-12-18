package com.zendov.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;

/**
 * DTO de solicitud para registrar un nuevo miembro del Staff en un evento.
 * El PIN de 8 dígitos será autogenerado por el sistema; no se recibe en este
 * DTO.
 * El eventoId se recibe como path variable en el controlador, no en el body.
 */
public record CrearStaffRequestDTO(

                @NotBlank(message = "El documento de identidad es obligatorio") String documentoIdentidad,

                @NotBlank(message = "El nombre completo es obligatorio") String nombreCompleto) {
}
