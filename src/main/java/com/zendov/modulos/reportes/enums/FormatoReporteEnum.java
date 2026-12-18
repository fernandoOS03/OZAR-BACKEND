package com.zendov.modulos.reportes.enums;

public enum FormatoReporteEnum {
    PDF("application/pdf", "pdf"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    XML("application/xml; charset=UTF-8", "xml");

    private final String contentType;
    private final String extension;

    FormatoReporteEnum(String contentType, String extension) {
        this.contentType = contentType;
        this.extension = extension;
    }

    public String getContentType() {
        return contentType;
    }

    public String getExtension() {
        return extension;
    }
}
