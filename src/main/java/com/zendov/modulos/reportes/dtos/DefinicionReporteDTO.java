package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.reportes.enums.CategoriaReporteEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;

import java.util.List;

public record DefinicionReporteDTO(
        TipoReporteEnum tipo,
        String nombre,
        CategoriaReporteEnum categoria,
        long totalRegistros,
        List<String> filtrosDisponibles,
        List<ColumnaReporteDTO> columnas
) {
}
