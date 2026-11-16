package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PageConfigDTO(
        @NotNull PageFormat format,
        @NotNull PageOrientation orientation,
        @NotNull @DecimalMin("0.0") BigDecimal marginCm,
        @NotNull @DecimalMin("0.0") BigDecimal gapCm,
        boolean cropMarks
) {}
