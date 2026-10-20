package com.zendov.shared.enums;

/**
 * Tipos de disparadores que activan el envío de un correo configurable.
 * Cada valor mapea a exactamente una {@code PlantillaCorreoEntity} en el schema
 * del tenant.
 */
public enum TipoDisparadorEnum {

    /** Se dispara al crear un participante (registro público o desde admin). */
    REGISTRO_INICIAL,

    /** Se dispara cuando el participante actualiza su información de transporte. */
    CONFIRMACION_TRANSPORTE,

    /**
     * Se dispara cuando el estado general del participante pasa a CONFIRMADO o
     * COMPLETADO.
     */
    CONFIRMACION_FINAL,

    /** Se dispara cuando se registra un pago exitoso. */
    CONFIRMACION_PAGO,

    /** Se dispara cuando se emite o entrega un boleto. */
    ENTREGA_BOLETO
}
