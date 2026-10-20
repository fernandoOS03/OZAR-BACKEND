package com.zendov.modulos.hoteles.dtos;

import java.util.List;
import java.util.UUID;
import com.zendov.modulos.hoteles.entities.HotelEntity;

public record HotelResponseDTO(
        UUID id,
        String nombre,
        String direccion,
        List<HabitacionResponseDTO> habitaciones) {
    public HotelResponseDTO(HotelEntity entity) {
        this(
                entity.getId(),
                entity.getNombre(),
                entity.getDireccion(),
                entity.getHabitaciones() != null
                        ? entity.getHabitaciones().stream().map(HabitacionResponseDTO::new).toList()
                        : List.of());
    }
}
