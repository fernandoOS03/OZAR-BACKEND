package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BadgeFixedZonesDTO(
        @NotBlank String titleField,
        @NotBlank String subtitleField,
        @NotBlank String qrField,
        @NotBlank String footerTextField,
        @NotNull String footerFallbackText
) {
    public static BadgeFixedZonesDTO defaultUniverseConference() {
        return new BadgeFixedZonesDTO(
                "fullName",
                "documentNumber",
                "qr",
                "management.groupName",
                "ATTENDEE"
        );
    }
}
