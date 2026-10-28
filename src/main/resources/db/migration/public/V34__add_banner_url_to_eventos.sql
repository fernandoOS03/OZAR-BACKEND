-- V34__add_banner_url_to_eventos.sql
-- Agregar columna banner_url para permitir imagen de banner por evento

ALTER TABLE public.eventos
    ADD COLUMN IF NOT EXISTS banner_url VARCHAR(1000);
