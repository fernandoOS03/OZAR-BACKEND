package com.zendov.modulos.hoteles.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

public record HotelRequestDTO(
        @NotBlank(message = "El nombre del hotel es obligatorio") String nombre,
        @NotBlank(message = "La dirección o ubicación es obligatoria") String direccion,
        List<@Valid HabitacionRequestDTO> habitaciones) {
}
