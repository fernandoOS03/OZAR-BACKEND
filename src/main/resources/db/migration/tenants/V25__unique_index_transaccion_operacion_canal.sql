-- ============================================================
-- Migración V25: Índice único para número de operación y canal de pago
-- Previene duplicados por concurrencia en transacciones activas (M-06)
-- ============================================================

CREATE UNIQUE INDEX IF NOT EXISTS uq_transaccion_operacion_canal
    ON transacciones (canal_pago_id, lower(numero_operacion))
    WHERE estado = 'ACTIVA' AND numero_operacion IS NOT NULL AND numero_operacion <> '';
