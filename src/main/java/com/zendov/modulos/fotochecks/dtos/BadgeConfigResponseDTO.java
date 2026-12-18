package com.zendov.modulos.fotochecks.dtos;

import java.util.UUID;

public record BadgeConfigResponseDTO(
        UUID eventId,
        boolean enabled,
        BadgeConfigDTO config,
        String accountProfileLogoUrl
) {
    public BadgeConfigResponseDTO(UUID eventId, boolean enabled, BadgeConfigDTO config) {
        this(eventId, enabled, config, null);
    }
}
