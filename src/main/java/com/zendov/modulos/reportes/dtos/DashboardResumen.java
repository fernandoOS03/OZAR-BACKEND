package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public record DashboardResumen(
        @JsonProperty("totalInscripciones") int totalInscripciones,
        @JsonProperty("completados") int completados,
        @JsonProperty("pendientes") int pendientes,
        @JsonProperty("ingresos") BigDecimal ingresos,
        @JsonProperty("tasaConversion") double tasaConversion) {
}
