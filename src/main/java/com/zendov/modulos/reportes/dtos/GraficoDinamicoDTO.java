package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record GraficoDinamicoDTO(
        @JsonProperty("fieldKey") String fieldKey,
        @JsonProperty("questionTitle") String questionTitle,
        @JsonProperty("type") String type,
        @JsonProperty("fieldType") String fieldType,
        @JsonProperty("totalAnswers") long totalAnswers,
        @JsonProperty("data") List<DataPointDTO> data) {
}
