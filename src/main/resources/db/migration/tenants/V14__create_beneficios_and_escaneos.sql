-- ============================================================
-- V14__create_beneficios_and_escaneos.sql
-- Migración de staff, beneficios y escaneos al esquema de tenant (evt_*)
-- Integra Foreign Key física a participantes(id), beneficios(id) y staff(id).
-- ============================================================

-- 1. Tabla de staff en el esquema del tenant
CREATE TABLE IF NOT EXISTS staff (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    documento_identidad VARCHAR(50) NOT NULL,
    pin_acceso VARCHAR(255) NOT NULL,
    nombre_completo VARCHAR(150) NOT NULL,
    estado_activo BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 2. Tabla de beneficios en el esquema del tenant (sin evento_id redundante)
CREATE TABLE IF NOT EXISTS beneficios (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre VARCHAR(150) NOT NULL,
    orden INT NOT NULL DEFAULT 0,
    estado BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 3. Tabla de escaneos en el esquema del tenant con FK física a participantes, beneficios y staff
CREATE TABLE IF NOT EXISTS escaneos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id UUID NOT NULL REFERENCES participantes(id) ON DELETE CASCADE,
    beneficio_id UUID NOT NULL REFERENCES beneficios(id) ON DELETE CASCADE,
    staff_id UUID REFERENCES staff(id),
    fecha_escaneo TIMESTAMP NOT NULL DEFAULT NOW(),
    estado BOOLEAN NOT NULL DEFAULT true,
    CONSTRAINT uq_escaneo_participante_beneficio UNIQUE (participante_id, beneficio_id)
);

-- 4. Índices operacionales
CREATE INDEX IF NOT EXISTS idx_staff_documento ON staff(documento_identidad);
CREATE INDEX IF NOT EXISTS idx_escaneos_participante ON escaneos(participante_id);
CREATE INDEX IF NOT EXISTS idx_escaneos_beneficio ON escaneos(beneficio_id);
CREATE INDEX IF NOT EXISTS idx_escaneos_fecha ON escaneos(fecha_escaneo DESC);
CREATE INDEX IF NOT EXISTS idx_beneficios_orden ON beneficios(orden ASC);
