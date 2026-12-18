package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record BadgeSizeDTO(
        @NotNull BadgePreset preset,
        @NotNull @DecimalMin("4.0") BigDecimal widthCm,
        @NotNull @DecimalMin("4.0") BigDecimal heightCm
) {}
