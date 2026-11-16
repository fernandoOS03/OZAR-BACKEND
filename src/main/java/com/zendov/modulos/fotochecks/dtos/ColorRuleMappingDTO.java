package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ColorRuleMappingDTO(
        @NotBlank String operator,
        @NotBlank String value,
        @NotBlank @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String color
) {}
