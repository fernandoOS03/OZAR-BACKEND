package com.zendov.modulos.hoteles.dtos;

import java.util.Map;
import java.util.UUID;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;

public record HabitacionResponseDTO(
        UUID id,
        UUID hotelId,
        String numero,
        Integer capacidadMax,
        String genero,
        Integer edadMinima,
        Integer edadMaxima,
        Map<String, Object> criteriosDinamicos,
        int ocupacionActual) {
    public HabitacionResponseDTO(
            UUID id,
            UUID hotelId,
            String numero,
            Integer capacidadMax,
            String genero,
            Integer edadMinima,
            Integer edadMaxima,
            Map<String, Object> criteriosDinamicos,
            Long ocupacionActual) {
        this(id, hotelId, numero, capacidadMax, genero, edadMinima, edadMaxima,
                criteriosDinamicos, Math.toIntExact(ocupacionActual));
    }

    public HabitacionResponseDTO(HabitacionEntity entity) {
        this(
                entity.getId(),
                entity.getHotel().getId(),
                entity.getNumero(),
                entity.getCapacidadMax(),
                entity.getGenero(),
                entity.getEdadMinima(),
                entity.getEdadMaxima(),
                entity.getCriteriosDinamicos(),
                entity.getParticipantes() != null ? entity.getParticipantes().size() : 0);
    }
}
