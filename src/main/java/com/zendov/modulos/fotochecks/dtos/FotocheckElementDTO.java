package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public record FotocheckElementDTO(
        @NotBlank String type,
        String field,
        String text,
        Double x,
        Double y,
        Double width,
        Double height,
        Map<String, String> style) {
    public FotocheckElementDTO {
        style = style == null ? Map.of() : Map.copyOf(style);
    }
}
