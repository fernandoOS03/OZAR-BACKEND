package com.zendov.modulos.viajes.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerificarViajeDTO(
                @NotBlank(message = "El número de documento es obligatorio") @Size(max = 50) String nroDocumento,

                @NotBlank(message = "El código de viaje es obligatorio") @Size(max = 20) String codigoViaje) {
}
