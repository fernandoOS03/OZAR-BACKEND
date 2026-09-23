-- ============================================================
-- V2__add_campos_formulario.sql
-- Migración incremental para asegurar la existencia de la tabla
-- campos_formulario en esquemas de tenants migrados con anterioridad.
-- ============================================================

CREATE TABLE IF NOT EXISTS campos_formulario (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    llave               VARCHAR(50) NOT NULL,
    etiqueta            VARCHAR(150) NOT NULL,
    tipo                VARCHAR(20) NOT NULL,
    requerido           BOOLEAN     NOT NULL DEFAULT false,
    opciones            JSONB,
    orden               INT         NOT NULL DEFAULT 0,
    es_esencial         BOOLEAN     NOT NULL DEFAULT false,
    reglas_validacion   JSONB
);
