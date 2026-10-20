package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record DashboardDemografia(
        @JsonProperty("porPais") List<DemografiaItemDTO> porPais,
        @JsonProperty("porGenero") List<DemografiaItemDTO> porGenero,
        @JsonProperty("porSede") List<DemografiaItemDTO> porSede) {
}
