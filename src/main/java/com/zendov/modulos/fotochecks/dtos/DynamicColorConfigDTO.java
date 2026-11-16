package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record DynamicColorConfigDTO(
        boolean enabled,
        String target,
        String fieldKey,
        @NotNull List<@Valid ColorRuleMappingDTO> mappings
) {}
