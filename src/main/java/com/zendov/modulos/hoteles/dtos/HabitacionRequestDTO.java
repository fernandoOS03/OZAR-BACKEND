package com.zendov.modulos.hoteles.dtos;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record HabitacionRequestDTO(
        @NotBlank(message = "El número de habitación es obligatorio") String numero,
        @NotNull(message = "El aforo es obligatorio") @Min(value = 1, message = "El aforo debe ser mayor a 0") Integer capacidadMax,
        String genero,
        Integer edadMinima,
        Integer edadMaxima,
        Map<String, Object> criteriosDinamicos) {
}
