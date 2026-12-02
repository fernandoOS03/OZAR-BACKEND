package com.zendov.modulos.pagos.dtos;

import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import com.zendov.shared.enums.MonedasEnum;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record TarifaResponseDTO(
        UUID id,
        String nombre,
        Map<MonedasEnum, BigDecimal> precios,
        LocalDate fechaInicio,
        LocalDate fechaFin,
        boolean esTarifaBase,
        Integer prioridad,
        List<CondicionTarifa> reglasCondicionales,
        String descripcion) {
    public TarifaResponseDTO {
        precios = (precios == null || precios.isEmpty()) ? Map.of() : Map.copyOf(precios);
        reglasCondicionales = (reglasCondicionales == null || reglasCondicionales.isEmpty())
                ? List.of()
                : List.copyOf(reglasCondicionales);
    }

    public TarifaResponseDTO(TarifaConfigEntity entity) {
        this(
                entity.getId(),
                entity.getNombre(),
                entity.getPrecios(),
                entity.getFechaInicio(),
                entity.getFechaFin(),
                entity.isEsTarifaBase(),
                entity.getPrioridad(),
                entity.getReglasCondicionales(),
                entity.getDescripcion());
    }
}
