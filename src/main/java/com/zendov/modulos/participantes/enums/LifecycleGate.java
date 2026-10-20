package com.zendov.modulos.participantes.enums;

public enum LifecycleGate {
    /**
     * Barrera de admisión requerida para transicionar de INSCRITO a CONFIRMADO (ej.
     * Pagos).
     */
    ADMISSION,

    /**
     * Barrera logística requerida para transicionar de CONFIRMADO a COMPLETADO (ej.
     * Hoteles, Grupos, Fotochecks).
     */
    LOGISTICS
}
