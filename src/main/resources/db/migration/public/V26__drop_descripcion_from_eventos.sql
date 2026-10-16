-- V26__drop_descripcion_from_eventos.sql
-- La descripción del evento deja de formar parte del modelo de negocio.
-- Se elimina la columna del catálogo global de eventos.
ALTER TABLE eventos DROP COLUMN IF EXISTS descripcion;
