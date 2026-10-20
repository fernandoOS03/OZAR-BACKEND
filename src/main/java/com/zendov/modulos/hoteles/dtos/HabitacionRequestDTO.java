package com.zendov.modulos.hoteles.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record HabitacionRequestDTO(
        @NotBlank(message = "El número de habitación es obligatorio") String numero,
        @NotNull(message = "La capacidad máxima es obligatoria") Integer capacidadMax,
        String genero,
        Integer edadMinima,
        Integer edadMaxima,
        Map<String, Object> criteriosDinamicos) {
}
