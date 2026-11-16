package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record BadgeFieldDTO(
        @NotBlank @Size(max = 150) String key,
        @Size(max = 100) String label,
        @Size(max = 100) String prefix,
        @Min(0) int order,
        @NotNull @DecimalMin("0.1") @DecimalMax("72") BigDecimal fontSize,
        boolean bold,
        @Min(1) @Max(10) int maxLines,
        @NotNull @Valid FieldFallbackDTO fallback
) {}
