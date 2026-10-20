package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GrupoBalanceDTO(
        @JsonProperty("grupoId") String grupoId,
        @JsonProperty("grupoNombre") String grupoNombre,
        @JsonProperty("genero") String genero,
        @JsonProperty("totalMiembros") int totalMiembros,
        @JsonProperty("capacidadMaxima") int capacidadMaxima,
        @JsonProperty("edadMinima") int edadMinima,
        @JsonProperty("edadMaxima") int edadMaxima) {
}
