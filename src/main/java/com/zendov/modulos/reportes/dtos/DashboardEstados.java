package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

public record DashboardEstados(
        @JsonProperty("estadoGeneral") Map<String, Long> estadoGeneral,
        @JsonProperty("estadoPago") Map<String, Long> estadoPago,
        @JsonProperty("estadoTransporte") Map<String, Long> estadoTransporte,
        @JsonProperty("estadoGrupo") Map<String, Long> estadoGrupo,
        @JsonProperty("estadoHospedaje") Map<String, Long> estadoHospedaje) {
}
