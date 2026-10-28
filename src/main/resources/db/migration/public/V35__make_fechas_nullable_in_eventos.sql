-- V35__make_fechas_nullable_in_eventos.sql
-- Permite crear eventos sin fecha de inicio ni fecha de fin obligatorias.

ALTER TABLE public.eventos ALTER COLUMN fecha_inicio DROP NOT NULL;
ALTER TABLE public.eventos ALTER COLUMN fecha_fin DROP NOT NULL;
