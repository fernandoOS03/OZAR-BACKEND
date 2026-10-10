package com.goodNews.genesis.modulos.pagos.dtos;

import com.goodNews.genesis.modulos.pagos.entities.TarifaConfigEntity;
import com.goodNews.genesis.modulos.pagos.models.CondicionTarifa;
import com.goodNews.genesis.shared.enums.MonedasEnum;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TarifaResponseDTO(
        UUID id,
        String nombre,
        java.util.Map<MonedasEnum, BigDecimal> precios,
        LocalDate fechaInicio,
        LocalDate fechaFin,
        boolean esTarifaBase,
        Integer prioridad,
        List<CondicionTarifa> reglasCondicionales,
        String descripcion
) {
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
            entity.getDescripcion()
        );
    }
}
