-- Permitir valores nulos en categoria_tarifa cuando no hay tarifa base configurada en el evento
ALTER TABLE participantes ALTER COLUMN categoria_tarifa DROP NOT NULL;
ALTER TABLE participantes ALTER COLUMN categoria_tarifa DROP DEFAULT;
