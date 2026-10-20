package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record ReporteModulosDTO(
        @JsonProperty("hoteles") List<HotelOcupacionDTO> hoteles,
        @JsonProperty("grupos") List<GrupoBalanceDTO> grupos,
        @JsonProperty("metodosPago") List<MetodoPagoDTO> metodosPago,
        @JsonProperty("transportes") List<DemografiaItemDTO> transportes) {
}
