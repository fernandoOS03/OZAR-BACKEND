package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;

public record ColumnaReporteDTO(
        String key,
        String label,
        boolean defaultVisible,
        String align,
        TipoDatoColumnaEnum tipoDato,
        boolean dinamica
) {
}
