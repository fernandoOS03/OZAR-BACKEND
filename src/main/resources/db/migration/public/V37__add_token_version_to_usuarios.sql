-- V37__add_token_version_to_usuarios.sql
-- Control de sesiones concurrentes y revocación global por cambio de contraseña (M-16).
-- Al cambiar de contraseña, se incrementa token_version, invalidando tokens previos.

ALTER TABLE public.usuarios
    ADD COLUMN IF NOT EXISTS token_version INT NOT NULL DEFAULT 1;
