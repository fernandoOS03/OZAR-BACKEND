package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

public record BadgeConfigDTO(
        @NotNull Integer schemaVersion,
        @NotBlank String templateCode,
        @NotNull @Valid BadgeSizeDTO badge,
        @NotNull @Valid BadgeHeaderDTO header,
        @NotNull @Valid BadgeFixedZonesDTO fixedZones,
        @NotNull List<@Valid BadgeFieldDTO> fields,
        @NotNull @Valid BadgeBaseStyleDTO baseStyle,
        @NotNull List<@Valid BadgeVariantDTO> variants
) {
    public static BadgeConfigDTO defaultUniverseConference() {
        return new BadgeConfigDTO(
                2,
                "UNIVERSE_CONFERENCE",
                new BadgeSizeDTO(BadgePreset.A6, BigDecimal.valueOf(10.5), BigDecimal.valueOf(14.8)),
                new BadgeHeaderDTO(null, true),
                BadgeFixedZonesDTO.defaultUniverseConference(),
                List.of(
                        new BadgeFieldDTO(
                                "management.hotelName",
                                "Hotel",
                                "",
                                1,
                                BigDecimal.valueOf(11.0),
                                true,
                                1,
                                new FieldFallbackDTO(FallbackMode.HIDE, null)
                        ),
                        new BadgeFieldDTO(
                                "management.roomNumber",
                                "Habitación",
                                "",
                                2,
                                BigDecimal.valueOf(10.0),
                                false,
                                1,
                                new FieldFallbackDTO(FallbackMode.HIDE, null)
                        )
                ),
                BadgeBaseStyleDTO.defaultUniverseConference(),
                List.of()
        );
    }
}
