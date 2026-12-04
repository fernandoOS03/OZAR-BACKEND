package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.reportes.enums.TipoReporteEnum;

import java.util.List;
import java.util.Map;

public record VistaPreviaReporteResponseDTO(
        TipoReporteEnum tipo,
        String titulo,
        List<ColumnaReporteDTO> columnasSeleccionadas,
        List<IndicadorReporteDTO> indicadores,
        List<Map<String, Object>> filas,
        int page,
        int size,
        long totalRegistros,
        int totalPaginas
) {
}
