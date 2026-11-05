package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record GraficoDinamicoDTO(
        @JsonProperty("fieldKey") String fieldKey,
        @JsonProperty("questionTitle") String questionTitle,
        @JsonProperty("type") String type, // "PIE", "BAR", "DONUT"
        @JsonProperty("fieldType") String fieldType, // "SELECT", "RADIO", "CHECKBOX", "BOOLEAN", etc.
        @JsonProperty("totalAnswers") long totalAnswers,
        @JsonProperty("data") List<DataPointDTO> data) {
}
