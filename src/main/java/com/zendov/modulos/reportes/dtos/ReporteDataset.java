package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.reportes.enums.TipoReporteEnum;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record ReporteDataset(
        UUID eventoId,
        String nombreEvento,
        String slugEvento,
        TipoReporteEnum tipo,
        String titulo,
        LocalDateTime generadoEn,
        Map<String, String> filtrosAplicados,
        List<ColumnaReporteDTO> columnas,
        List<IndicadorReporteDTO> indicadores,
        List<Map<String, Object>> filas,
        long totalRegistros,
        ResolvedLogo logo
) {
}
