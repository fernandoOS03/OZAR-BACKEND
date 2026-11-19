package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.constraints.NotNull;

public record BadgeFixedZonesDTO(
        @NotNull String titleField,
        @NotNull String subtitleField,
        @NotNull String qrField,
        @NotNull String footerTextField,
        @NotNull String footerFallbackText
) {
    public static BadgeFixedZonesDTO defaultUniverseConference() {
        return new BadgeFixedZonesDTO(
                "fullName",
                "documentNumber",
                "qr",
                "management.groupName",
                ""
        );
    }
}
