-- ============================================================
-- V16__fix_usuarios_roles.sql
-- Normalizar el campo `rol` con CHECK constraint explícito.
-- Vincular eventos con su organizador (trazabilidad).
-- ============================================================

-- 1. Normalizar valores existentes de rol
UPDATE public.usuarios
SET rol = CASE
    WHEN rol IS NULL OR TRIM(rol) = '' THEN 'ORGANIZADOR'
    WHEN UPPER(TRIM(rol)) IN ('ADMIN', 'SUPERADMIN', 'SUPER_ADMIN', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN') THEN 'SUPER_ADMIN'
    ELSE 'ORGANIZADOR'
END;

-- 2. Constraint de dominio sobre los roles permitidos en el sistema
ALTER TABLE public.usuarios
    ADD CONSTRAINT chk_usuarios_rol
    CHECK (rol IN ('SUPER_ADMIN', 'ORGANIZADOR'));

-- 3. Hacer el campo rol obligatorio
ALTER TABLE public.usuarios
    ALTER COLUMN rol SET NOT NULL;

-- 4. Vincular cada evento con el organizador que lo creó
ALTER TABLE public.eventos
    ADD COLUMN IF NOT EXISTS organizador_id UUID REFERENCES public.usuarios(user_id) ON DELETE SET NULL;

-- 5. Índice para que el organizador pueda listar sus propios eventos eficientemente
CREATE INDEX IF NOT EXISTS idx_eventos_organizador
    ON public.eventos(organizador_id)
    WHERE organizador_id IS NOT NULL;

-- 6. Índice en tenant_id para el TenantFilter (lookup crítico en cada request)
CREATE INDEX IF NOT EXISTS idx_eventos_tenant_activo
    ON public.eventos(tenant_id, activo);
