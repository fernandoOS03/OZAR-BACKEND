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
        @JsonProperty("modulos") ReporteModulosDTO modulos,
        @JsonProperty("parcial") Boolean parcial) {

    public DashboardResponse(DashboardResumen resumen,
            DashboardEstados estados,
            List<RegistroPorDiaDTO> registrosPorDia,
            DashboardDemografia demografia,
            List<CampoAnaliticaDTO> camposDinamicos,
            List<GraficoDinamicoDTO> graficos,
            ReporteModulosDTO modulos) {
        this(resumen, estados, registrosPorDia, demografia, camposDinamicos, graficos, modulos, false);
    }
}
