-- V24__clean_unused_payment_columns.sql
-- Eliminación de campos y tablas no utilizados en el módulo de pagos

-- 1. Eliminar campos bancarios y de billetera no utilizados en canal_pago
ALTER TABLE canal_pago
    DROP COLUMN IF EXISTS titular,
    DROP COLUMN IF EXISTS nombre_banco,
    DROP COLUMN IF EXISTS numero_cuenta,
    DROP COLUMN IF EXISTS cci,
    DROP COLUMN IF EXISTS telefono_billetera,
    DROP COLUMN IF EXISTS instrucciones,
    DROP COLUMN IF EXISTS qr_url;

-- 2. Eliminar columna residual 'categoria' en configuracion_tarifa
ALTER TABLE configuracion_tarifa
    DROP COLUMN IF EXISTS categoria;

-- 3. Eliminar tabla obsoleta configuracion_forma_pago (sustituida completamente por canal_pago)
DROP TABLE IF EXISTS configuracion_forma_pago CASCADE;
