package com.zendov.modulos.hoteles.dtos;

import java.util.List;
import java.util.UUID;

public record AsignacionHabitacionesResultadoDTO(
        int totalAsignados,
        int totalSinHabitacion,
        List<UUID> sinHabitacionIds) {
}
