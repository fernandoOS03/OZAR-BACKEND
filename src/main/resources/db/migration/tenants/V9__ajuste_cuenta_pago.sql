-- Ajuste de cuenta_pago:
-- 1. Asignar 'USD' como valor por defecto para codigo_moneda y actualizar registros nulos
ALTER TABLE cuenta_pago ALTER COLUMN codigo_moneda SET DEFAULT 'USD';
UPDATE cuenta_pago SET codigo_moneda = 'USD' WHERE codigo_moneda IS NULL;

-- 2. Añadir columna tarifa_estimada para almacenar la tarifa calculada antes de congelarla
ALTER TABLE cuenta_pago ADD COLUMN IF NOT EXISTS tarifa_estimada NUMERIC(12,2);
