-- ============================================================
-- V18__fix_escaneos_constraints.sql
-- SCOPE: Agregar evento_id directo — evita cross-schema JOIN para auditoría global.
-- INTEGRIDAD: UNIQUE (participante_id, beneficio_id) — canjeo único estricto.
-- RENDIMIENTO: Índices para acreditación en tiempo real.
--
-- NOTA ARQUITECTÓNICA: participante_id NO tiene FK declarada porque
-- referencia a {tenant_schema}.participantes. PostgreSQL no soporta
-- FK cross-schema. La integridad se garantiza a nivel de aplicación.
-- ============================================================

-- 1. Agregar evento_id para scope de auditoría global sin cross-schema query
ALTER TABLE public.escaneos
    ADD COLUMN IF NOT EXISTS evento_id UUID REFERENCES public.eventos(id) ON DELETE CASCADE;

-- 2. Poblar evento_id desde beneficios (que ya tiene evento_id)
UPDATE public.escaneos e
SET evento_id = b.evento_id
FROM public.beneficios b
WHERE e.beneficio_id = b.id
  AND e.evento_id IS NULL;

-- 3. Hacer evento_id obligatorio (después de poblar datos históricos)
ALTER TABLE public.escaneos
    ALTER COLUMN evento_id SET NOT NULL;

-- 4. INTEGRIDAD CRÍTICA: Previene redención duplicada del mismo beneficio.
--    Si el mismo participante intenta canjear el mismo beneficio dos veces,
--    la BD rechaza la segunda inserción con UNIQUE violation — sin race condition.
ALTER TABLE public.escaneos
    ADD CONSTRAINT uq_escaneo_participante_beneficio
    UNIQUE (participante_id, beneficio_id);

-- 5. Consultas de acreditación en tiempo real (alta frecuencia durante evento)
CREATE INDEX IF NOT EXISTS idx_escaneos_evento_fecha
    ON public.escaneos(evento_id, fecha_escaneo DESC);

-- 6. Verificación rápida: ¿este participante ya canjeó? (pre-check antes de insertar)
CREATE INDEX IF NOT EXISTS idx_escaneos_participante
    ON public.escaneos(participante_id);
