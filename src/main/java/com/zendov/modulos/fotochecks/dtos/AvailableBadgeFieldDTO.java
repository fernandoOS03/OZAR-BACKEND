package com.zendov.modulos.fotochecks.dtos;

import java.util.List;

public record AvailableBadgeFieldDTO(
        String key,
        String label,
        BadgeFieldSource source,
        BadgeFieldValueType valueType,
        boolean required,
        boolean configurable,
        boolean colorable,
        List<String> options
) {}
