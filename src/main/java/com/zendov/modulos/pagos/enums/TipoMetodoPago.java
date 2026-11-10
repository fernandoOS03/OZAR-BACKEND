package com.zendov.modulos.pagos.enums;

/**
 * Categoría macro de método de pago. Invariable en código; usada para agrupación
 * contable, semillas por defecto y reglas de negocio en {@code CanalPagoService}.
 * Los organismos específicos (BCP, Yape, etc.) se gestionan en {@code canal_pago}.
 */
public enum TipoMetodoPago {
    EFECTIVO,
    TRANSFERENCIA_BANCARIA,
    BILLETERA_DIGITAL,
    TARJETA_POS,
    OTRO
}
