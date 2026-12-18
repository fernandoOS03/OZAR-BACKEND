package com.zendov.modulos.scanner.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record EscaneoSyncItemDTO(
        @NotBlank(message = "El ID o documento del participante es obligatorio")
        @Size(max = 50, message = "El identificador del participante no debe exceder los 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El identificador del participante contiene caracteres inválidos")
        String idParticipante,

        @NotNull(message = "El timestamp del escaneo es obligatorio")
        Long timestampEscaneo,

        @NotNull(message = "El ID del beneficio es obligatorio")
        UUID beneficioId,

        String staffId,
        String deviceId,

        @Size(max = 50, message = "El documento de identidad no debe exceder los 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El documento de identidad contiene caracteres inválidos")
        String documentoIdentidad,

        @Size(max = 50, message = "El código de viaje no debe exceder los 50 caracteres")
        @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El código de viaje contiene caracteres inválidos")
        String codigoViaje) {

    public EscaneoSyncItemDTO(String idParticipante, Long timestampEscaneo, UUID beneficioId, String staffId,
            String deviceId) {
        this(idParticipante, timestampEscaneo, beneficioId, staffId, deviceId, null, null);
    }
}
