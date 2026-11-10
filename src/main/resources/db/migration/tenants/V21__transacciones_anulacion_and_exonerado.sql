-- ============================================================
-- Migración V21: Anulación de transacciones y soporte de estado
-- ============================================================

-- 1. Columna estado en transacciones (ACTIVA, ANULADA)
ALTER TABLE transacciones
    ADD COLUMN IF NOT EXISTS estado VARCHAR(20) NOT NULL DEFAULT 'ACTIVA';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_transaccion_estado'
    ) THEN
        ALTER TABLE transacciones
            ADD CONSTRAINT chk_transaccion_estado
            CHECK (estado IN ('ACTIVA', 'ANULADA'));
    END IF;
END $$;

-- 2. Columna registrado_por (UUID, nullable)
ALTER TABLE transacciones
    ADD COLUMN IF NOT EXISTS registrado_por UUID;

-- 3. Índice en (cuenta_pago_id, estado) para búsquedas de transacciones activas
CREATE INDEX IF NOT EXISTS idx_transacciones_cuenta_estado
    ON transacciones (cuenta_pago_id, estado);
