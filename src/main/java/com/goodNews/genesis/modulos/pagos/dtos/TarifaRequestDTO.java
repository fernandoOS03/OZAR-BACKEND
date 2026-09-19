package com.goodNews.genesis.modulos.pagos.dtos;

import com.goodNews.genesis.shared.enums.MonedasEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

public record TarifaRequestDTO(
        @NotNull(message = "El monto es obligatorio")
        @Positive(message = "El monto debe ser mayor a cero")
        BigDecimal monto,

        @NotNull(message = "La fecha de inicio es obligatoria")
        LocalDate fechaInicio,

        @NotNull(message = "La fecha de fin es obligatoria")
        LocalDate fechaFin,

        @NotNull(message = "La moneda es obligatoria")
        MonedasEnum moneda,

        /**
         * Categoría del participante para esta tarifa.
         * Por defecto GENERAL si no se especifica.
         * Ejemplos: GENERAL, ADULTO, NIÑO, VIP.
         */
        @NotBlank(message = "La categoría es obligatoria")
        String categoria,

        String descripcion
) {}
