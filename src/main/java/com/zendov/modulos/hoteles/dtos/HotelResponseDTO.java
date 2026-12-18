package com.zendov.modulos.hoteles.dtos;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.zendov.modulos.hoteles.entities.HotelEntity;

public record HotelResponseDTO(
        UUID id,
        String nombre,
        String direccion,
        List<HabitacionResponseDTO> habitaciones) {
    public HotelResponseDTO(HotelEntity entity, Map<UUID, Long> ocupacionPorHabitacion) {
        this(
                entity.getId(),
                entity.getNombre(),
                entity.getDireccion(),
                entity.getHabitaciones() != null
                        ? entity.getHabitaciones().stream()
                                .map(h -> new HabitacionResponseDTO(
                                        h,
                                        ocupacionPorHabitacion != null && h.getId() != null
                                                ? Math.toIntExact(ocupacionPorHabitacion.getOrDefault(h.getId(), 0L))
                                                : 0))
                                .toList()
                        : List.of());
    }
}
