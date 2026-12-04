package com.zendov.modulos.reportes.enums;

public enum TipoReporteEnum {
    CONSOLIDADO("Consolidado del Evento"),
    ASISTENTES("Asistentes"),
    PAGOS("Cuentas y Pagos"),
    MOVIMIENTOS("Movimientos de Caja"),
    CHECKIN("Check-In y Acreditación"),
    GRUPOS("Grupos"),
    HOTELES("Hoteles y Habitaciones"),
    VIAJES("Viajes y Logística");

    private final String titulo;

    TipoReporteEnum(String titulo) {
        this.titulo = titulo;
    }

    public String getTitulo() {
        return titulo;
    }
}
