package com.goodNews.genesis.modulos.hoteles.dtos;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

public record HotelRequestDTO(
    @NotBlank(message = "El nombre del hotel es obligatorio")
    String nombre,
    String direccion,
    List<HabitacionRequestDTO> habitaciones
) {}
