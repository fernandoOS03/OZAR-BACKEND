package com.zendov.modulos.reportes.dtos;

public record ReporteExportResult(
        byte[] contenido,
        String nombreArchivo,
        String contentType
) {
}
