package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DashboardResumen(
        @JsonProperty("totalInscripciones") int totalInscripciones,
        @JsonProperty("completados") int completados,
        @JsonProperty("pendientes") int pendientes,
        @JsonProperty("ingresos") double ingresos,
        @JsonProperty("tasaConversion") double tasaConversion) {
}
