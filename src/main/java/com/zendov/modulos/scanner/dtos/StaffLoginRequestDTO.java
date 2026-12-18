package com.zendov.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * DTO de solicitud para el login del Staff en la app móvil zendov Events Scanner (M-10).
 * El staff se autentica con su documento de identidad y un PIN de 8 dígitos numéricos.
 */
public record StaffLoginRequestDTO(

        @NotBlank(message = "El documento de identidad es obligatorio")
        String documentoIdentidad,

        @NotBlank(message = "El PIN de acceso es obligatorio")
        @Pattern(regexp = "^[0-9]{8}$", message = "El PIN debe tener exactamente 8 dígitos numéricos")
        String pinAcceso
) {
}
