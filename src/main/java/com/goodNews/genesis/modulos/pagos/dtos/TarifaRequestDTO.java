package com.goodNews.genesis.modulos.pagos.dtos;

import com.goodNews.genesis.shared.enums.MonedasEnum;
import com.goodNews.genesis.modulos.pagos.models.CondicionTarifa;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TarifaRequestDTO(
        @NotBlank(message = "El nombre de la tarifa es obligatorio")
        String nombre,

        @NotNull(message = "Debe enviar al menos un precio")
        java.util.Map<MonedasEnum, BigDecimal> precios,

        @NotNull(message = "La fecha de inicio es obligatoria")
        LocalDate fechaInicio,

        @NotNull(message = "La fecha de fin es obligatoria")
        LocalDate fechaFin,

        boolean esTarifaBase,

        Integer prioridad,

        List<CondicionTarifa> reglasCondicionales,

        String descripcion
) {}
