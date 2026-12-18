package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FieldFallbackDTO(
        @NotNull FallbackMode mode,
        @Size(max = 200) String text
) {}
