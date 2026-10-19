package com.zendov.eventos.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO de solicitud para el login del Staff en la app móvil Ozar Events Scanner.
 * El staff se autentica con su documento de identidad y el PIN de 6 dígitos
 * que le fue asignado al ser registrado en el sistema.
 * Puede enviar opcionalmente eventoSlug o tenantId para resolver el esquema del tenant.
 */
public record StaffLoginRequestDTO(

        @NotBlank(message = "El documento de identidad es obligatorio")
        String documentoIdentidad,

        @NotBlank(message = "El PIN de acceso es obligatorio")
        @Size(min = 6, max = 6, message = "El PIN debe tener exactamente 6 dígitos")
        String pinAcceso,

        String eventoSlug,

        String tenantId
) {
    public StaffLoginRequestDTO(String documentoIdentidad, String pinAcceso) {
        this(documentoIdentidad, pinAcceso, null, null);
    }
}
