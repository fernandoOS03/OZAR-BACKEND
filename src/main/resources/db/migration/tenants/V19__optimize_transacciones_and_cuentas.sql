-- Migración V19: Optimización de índices para consulta de cuentas de cobro y transacciones
CREATE INDEX IF NOT EXISTS idx_transacciones_cuenta_fecha ON transacciones (cuenta_pago_id, fecha_registro DESC);
