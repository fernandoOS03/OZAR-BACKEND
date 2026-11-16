package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record BadgeStyleDTO(
        @NotNull BadgeStyleTemplate template,
        @NotNull @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String backgroundColor,
        @NotNull @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String accentColor,
        @NotNull @jakarta.validation.Valid DynamicColorConfigDTO dynamicColor
) {}
