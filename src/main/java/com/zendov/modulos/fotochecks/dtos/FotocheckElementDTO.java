package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record FotocheckElementDTO(
        @NotBlank String type,
        String field,
        String text,
        Double x,
        Double y,
        Double width,
        Double height,
        @Size(max = 30) Map<String, String> style) {
    public FotocheckElementDTO {
        style = style == null ? Map.of() : Map.copyOf(style);
    }
}
