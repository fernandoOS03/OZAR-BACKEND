package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record BadgeVariantDTO(
        @NotBlank String id,
        @NotBlank String name,
        @NotNull @Valid BadgeConditionDTO condition,
        @NotBlank @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "footerBandColor debe ser un color hexadecimal válido")
        String footerBandColor
) {}
