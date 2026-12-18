package com.zendov.modulos.scanner.dtos;

import java.util.UUID;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegistrarEscaneoRequestDTO(
        @NotNull(message = "El ID del beneficio es obligatorio")
        UUID beneficioId,

        @Size(max = 50, message = "El documento de identidad no debe exceder los 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El documento de identidad contiene caracteres inválidos")
        String documentoIdentidad,

        @Size(max = 50, message = "El código de viaje no debe exceder los 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El código de viaje contiene caracteres inválidos")
        String codigoViaje,

        UUID participanteId) {
}
