-- V6__add_transaccion_metodo_pago.sql
-- Agrega columnas para el registro del método de pago detallado en las transacciones

ALTER TABLE transacciones ADD COLUMN IF NOT EXISTS metodo_pago VARCHAR(30);
ALTER TABLE transacciones ADD COLUMN IF NOT EXISTS entidad_financiera VARCHAR(100);
ALTER TABLE transacciones ADD COLUMN IF NOT EXISTS numero_operacion VARCHAR(100);
