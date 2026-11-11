package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record FotocheckExportRequestDTO(
        @NotNull @Valid FotocheckLayoutDTO layout,
        @NotEmpty @Size(max = 50) List<@Valid FotocheckElementDTO> elements,
        @Size(max = 50) List<@Valid FotocheckRuleDTO> rules,
        @Size(max = 30) Map<String, String> cardStyle,
        List<UUID> grupoIds,
        UUID grupoId,
        @Min(0) Integer page,
        @Min(1) @Max(500) Integer size) {

    public FotocheckExportRequestDTO {
        rules = rules == null ? List.of() : List.copyOf(rules);
        cardStyle = cardStyle == null ? Map.of() : Map.copyOf(cardStyle);
        if (grupoIds == null && grupoId != null) {
            grupoIds = List.of(grupoId);
        } else if (grupoIds == null) {
            grupoIds = List.of();
        } else {
            grupoIds = List.copyOf(grupoIds);
        }
    }

    public FotocheckExportRequestDTO(
            FotocheckLayoutDTO layout,
            List<FotocheckElementDTO> elements,
            List<FotocheckRuleDTO> rules,
            Map<String, String> cardStyle) {
        this(layout, elements, rules, cardStyle, List.of(), null, null, null);
    }

    public FotocheckExportRequestDTO(
            FotocheckLayoutDTO layout,
            List<FotocheckElementDTO> elements,
            List<FotocheckRuleDTO> rules,
            Map<String, String> cardStyle,
            List<UUID> grupoIds,
            Integer page,
            Integer size) {
        this(layout, elements, rules, cardStyle, grupoIds, null, page, size);
    }
}
