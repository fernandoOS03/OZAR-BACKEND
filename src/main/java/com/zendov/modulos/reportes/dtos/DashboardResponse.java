package com.zendov.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record DashboardResponse(
        @JsonProperty("resumen") DashboardResumen resumen,
        @JsonProperty("estados") DashboardEstados estados,
        @JsonProperty("registrosPorDia") List<RegistroPorDiaDTO> registrosPorDia,
        @JsonProperty("demografia") DashboardDemografia demografia,
        @JsonProperty("camposDinamicos") List<CampoAnaliticaDTO> camposDinamicos,
        @JsonProperty("graficos") List<GraficoDinamicoDTO> graficos,
        @JsonProperty("modulos") ReporteModulosDTO modulos) {
}
