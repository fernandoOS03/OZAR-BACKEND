package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MetodoPagoDTO(
        @JsonProperty("metodoPago") String metodoPago,
        @JsonProperty("cantidadTransacciones") long cantidadTransacciones,
        @JsonProperty("montoTotal") double montoTotal) {
}
