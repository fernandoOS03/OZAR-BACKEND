package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record CampoAnaliticaDTO(
        @JsonProperty("llave") String llave,
        @JsonProperty("etiqueta") String etiqueta,
        @JsonProperty("tipo") String tipo,
        @JsonProperty("totalRespuestas") long totalRespuestas,
        @JsonProperty("opciones") List<DemografiaItemDTO> opciones) {
}
