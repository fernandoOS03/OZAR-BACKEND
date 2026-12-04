package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.eventos.enums.EstadoEvento;

import java.util.List;
import java.util.UUID;

public record CatalogoReportesResponseDTO(
        UUID eventoId,
        String nombreEvento,
        String slug,
        EstadoEvento estadoEvento,
        List<DefinicionReporteDTO> reportes,
        List<OpcionFiltroDTO> grupos,
        List<OpcionFiltroDTO> hoteles,
        List<OpcionFiltroDTO> beneficios
) {
}
