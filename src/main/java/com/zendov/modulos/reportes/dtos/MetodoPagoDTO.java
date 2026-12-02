package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public record MetodoPagoDTO(
        @JsonProperty("metodoPago") String metodoPago,
        @JsonProperty("cantidadTransacciones") long cantidadTransacciones,
        @JsonProperty("montoTotal") BigDecimal montoTotal) {
}
