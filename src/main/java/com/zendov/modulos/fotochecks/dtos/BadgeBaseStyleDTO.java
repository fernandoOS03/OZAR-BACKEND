package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record BadgeBaseStyleDTO(
        @NotBlank @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "backgroundColor debe ser un color hexadecimal válido")
        String backgroundColor,

        @NotBlank @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "footerBandColor debe ser un color hexadecimal válido")
        String footerBandColor
) {
    public static BadgeBaseStyleDTO defaultUniverseConference() {
        return new BadgeBaseStyleDTO("#F7F5EE", "#2E7CF6");
    }
}
