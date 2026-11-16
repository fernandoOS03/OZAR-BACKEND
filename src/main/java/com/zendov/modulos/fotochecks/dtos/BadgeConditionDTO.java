package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BadgeConditionDTO(
        @NotBlank String fieldKey,
        @NotNull ColorRuleOperator operator,
        @NotNull String value
) {}
