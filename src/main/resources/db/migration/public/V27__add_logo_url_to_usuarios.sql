-- V27__add_logo_url_to_usuarios.sql
-- Agregar columna logo_url para soporte de marca de agua y logos de perfiles de usuario

ALTER TABLE usuarios 
    ADD COLUMN IF NOT EXISTS logo_url VARCHAR(500);
