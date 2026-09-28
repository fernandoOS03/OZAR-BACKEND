-- V7__create_scanner_tables.sql
-- Tablas del módulo de scanner/códigos de barras

-- ============================================================
-- Staff (personal autorizado para escanear)
-- ============================================================
CREATE TABLE IF NOT EXISTS public.staff (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    documento_identidad VARCHAR(50) NOT NULL,
    pin_acceso VARCHAR(255) NOT NULL,
    nombre_completo VARCHAR(150) NOT NULL,
    pin_plano VARCHAR(50),
    evento_id UUID NOT NULL REFERENCES public.eventos(id),
    estado_activo BOOLEAN NOT NULL DEFAULT true
);

-- ============================================================
-- Beneficios (beneficios asociados a un evento)
-- ============================================================
CREATE TABLE IF NOT EXISTS public.beneficios (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre VARCHAR(150) NOT NULL,
    orden INT NOT NULL DEFAULT 0,
    estado BOOLEAN NOT NULL DEFAULT true,
    evento_id UUID NOT NULL REFERENCES public.eventos(id)
);

-- ============================================================
-- Escaneos (registros de escaneo de códigos)
-- ============================================================
-- NOTA: participante_id referencia a la tabla participantes del schema
-- del tenant (no se puede crear FK cross-schema en PostgreSQL).
-- La integridad referencial se maneja a nivel de aplicación.
CREATE TABLE IF NOT EXISTS public.escaneos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id UUID NOT NULL,
    beneficio_id UUID NOT NULL REFERENCES public.beneficios(id),
    staff_id UUID REFERENCES public.staff(id),
    fecha_escaneo TIMESTAMP NOT NULL,
    estado BOOLEAN NOT NULL DEFAULT true
);
