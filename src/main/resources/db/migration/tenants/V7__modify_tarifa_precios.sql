-- Modificar la tabla configuracion_tarifa para almacenar múltiples precios en formato JSONB

ALTER TABLE configuracion_tarifa DROP CONSTRAINT IF EXISTS uq_tarifa_categoria_periodo_moneda;

ALTER TABLE configuracion_tarifa ADD COLUMN precios JSONB DEFAULT '{}'::jsonb;

UPDATE configuracion_tarifa SET precios = jsonb_build_object(codigo_moneda, monto);

ALTER TABLE configuracion_tarifa DROP COLUMN monto;
ALTER TABLE configuracion_tarifa DROP COLUMN codigo_moneda;
