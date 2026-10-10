-- Permitir que tarifa_congelada y codigo_moneda sean anulables al momento de crear la cuenta,
-- ya que la tarifa multi-moneda se congela cuando se registra el primer abono o liquidación.

ALTER TABLE cuenta_pago ALTER COLUMN tarifa_congelada DROP NOT NULL;
ALTER TABLE cuenta_pago ALTER COLUMN codigo_moneda DROP NOT NULL;

ALTER TABLE cuenta_pago DROP CONSTRAINT IF EXISTS chk_cuenta_pago_saldo;

ALTER TABLE cuenta_pago ADD CONSTRAINT chk_cuenta_pago_saldo
    CHECK (total_abonado >= 0 AND (tarifa_congelada IS NULL OR total_abonado <= tarifa_congelada * 1.01));

-- Backfill: Crear cuenta_pago para participantes existentes que no tengan cuenta aún
INSERT INTO cuenta_pago (id, total_abonado, estado_pago, version, participante_id, created_at)
SELECT gen_random_uuid(), 0, 'PENDIENTE', 0, p.id, NOW()
FROM participantes p
WHERE NOT EXISTS (
    SELECT 1 FROM cuenta_pago cp WHERE cp.participante_id = p.id
);
