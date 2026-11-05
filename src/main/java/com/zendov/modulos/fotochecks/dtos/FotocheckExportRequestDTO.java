package com.zendov.modulos.fotochecks.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

public record FotocheckExportRequestDTO(
        @NotNull @Valid FotocheckLayoutDTO layout,
        @NotEmpty @Valid List<FotocheckElementDTO> elements,
        @Valid List<FotocheckRuleDTO> rules,
        Map<String, String> cardStyle) {
    public FotocheckExportRequestDTO {
        rules = rules == null ? List.of() : List.copyOf(rules);
        cardStyle = cardStyle == null ? Map.of() : Map.copyOf(cardStyle);
    }
}
