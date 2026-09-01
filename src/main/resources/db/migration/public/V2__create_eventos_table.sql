-- V2__create_eventos_table.sql
-- Catálogo global de eventos. Cada evento tiene su propio schema de BD (tenant).

CREATE TABLE eventos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    slug VARCHAR(100) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    descripcion TEXT,
    fecha_inicio DATE NOT NULL,
    fecha_fin DATE NOT NULL,
    requiere_pagos BOOLEAN NOT NULL DEFAULT TRUE,
    requiere_viajes BOOLEAN NOT NULL DEFAULT TRUE,
    requiere_hoteles BOOLEAN NOT NULL DEFAULT TRUE,
    requiere_grupos BOOLEAN NOT NULL DEFAULT TRUE,
    requiere_boletos BOOLEAN NOT NULL DEFAULT TRUE,
    tenant_id VARCHAR(100) NOT NULL UNIQUE
);
