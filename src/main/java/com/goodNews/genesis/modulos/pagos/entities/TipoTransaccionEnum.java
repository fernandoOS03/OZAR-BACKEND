package com.goodNews.genesis.modulos.pagos.entities;

/**
 * Tipo de movimiento financiero en una transacción.
 * El monto siempre es positivo — este campo indica la dirección del movimiento.
 */
public enum TipoTransaccionEnum {

    /**
     * El participante realizó un pago (ingreso de dinero al evento).
     */
    ABONO,

    /**
     * Se devolvió dinero al participante (egreso).
     */
    DEVOLUCION,

    /**
     * Corrección manual realizada por el administrador (ej: error de registro).
     */
    AJUSTE
}
