-- ============================================================
-- V17__fix_staff_security.sql
-- SEGURIDAD CRÍTICA: Eliminar pin_plano (credencial en texto plano).
-- INTEGRIDAD: UNIQUE (documento_identidad, evento_id) — sin staff duplicado por evento.
-- AUDITORÍA: Agregar created_at / updated_at.
-- ============================================================

-- 1. SEGURIDAD: Eliminar la columna con credencial en texto plano.
--    pin_acceso ya contiene el hash BCrypt — no se necesita el texto plano.
ALTER TABLE public.staff
    DROP COLUMN IF EXISTS pin_plano;

-- 2. INTEGRIDAD: Una persona no puede ser staff dos veces en el mismo evento.
--    Un staff puede ser asignado a OTRO evento con una fila diferente.
ALTER TABLE public.staff
    ADD CONSTRAINT uq_staff_documento_evento
    UNIQUE (documento_identidad, evento_id);

-- 3. AUDITORÍA: Cuándo fue creado y última vez actualizado.
ALTER TABLE public.staff
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT NOW();

-- 4. RENDIMIENTO: Filtrar staff activo por evento (operación frecuente en acreditación).
CREATE INDEX IF NOT EXISTS idx_staff_evento_activo
    ON public.staff(evento_id, estado_activo);
