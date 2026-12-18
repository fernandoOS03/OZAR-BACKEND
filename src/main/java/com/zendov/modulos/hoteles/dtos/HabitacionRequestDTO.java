package com.zendov.modulos.hoteles.dtos;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;

public record HabitacionRequestDTO(
        UUID id,
        @NotBlank(message = "El número de habitación es obligatorio") String numero,
        @NotNull(message = "El aforo es obligatorio") @Min(value = 1, message = "El aforo debe ser mayor a 0") Integer capacidadMax,
        String genero,
        @Min(value = 0, message = "La edad mínima no puede ser negativa") Integer edadMinima,
        @Min(value = 0, message = "La edad máxima no puede ser negativa") Integer edadMaxima,
        Map<String, Object> criteriosDinamicos) {

    public HabitacionRequestDTO(
            String numero,
            Integer capacidadMax,
            String genero,
            Integer edadMinima,
            Integer edadMaxima,
            Map<String, Object> criteriosDinamicos) {
        this(null, numero, capacidadMax, genero, edadMinima, edadMaxima, criteriosDinamicos);
    }
}
