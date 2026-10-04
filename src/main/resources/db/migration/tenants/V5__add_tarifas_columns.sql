-- V5__add_tarifas_columns.sql
-- Agrega las columnas adicionales para el rediseño del módulo de tarifas dinámicas

ALTER TABLE configuracion_tarifa ADD COLUMN IF NOT EXISTS nombre VARCHAR(100) NOT NULL DEFAULT 'Tarifa Base';
ALTER TABLE configuracion_tarifa ADD COLUMN IF NOT EXISTS es_tarifa_base BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE configuracion_tarifa ADD COLUMN IF NOT EXISTS prioridad INTEGER DEFAULT 0;
ALTER TABLE configuracion_tarifa ADD COLUMN IF NOT EXISTS reglas_condicionales JSONB DEFAULT '[]'::jsonb;
