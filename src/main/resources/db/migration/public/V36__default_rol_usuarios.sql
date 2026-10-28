-- V36__default_rol_usuarios.sql
-- La columna rol pasó a NOT NULL en V16, pero los registros creados por la
-- aplicación (que no gestiona roles) no la incluían, provocando un 409.

ALTER TABLE public.usuarios
    ALTER COLUMN rol SET DEFAULT 'ORGANIZADOR';
