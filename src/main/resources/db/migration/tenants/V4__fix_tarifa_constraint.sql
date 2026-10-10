ALTER TABLE configuracion_tarifa DROP CONSTRAINT uq_tarifa_categoria_periodo;
ALTER TABLE configuracion_tarifa ADD CONSTRAINT uq_tarifa_categoria_periodo_moneda UNIQUE (fecha_inicio, fecha_fin, categoria, codigo_moneda);
