-- ============================================================================
-- V2__evento_estado_finalizado.sql
-- Agrega ciclo de vida operativo (ACTIVO / FINALIZADO) a public.eventos.
-- ============================================================================

ALTER TABLE public.eventos
    ADD COLUMN IF NOT EXISTS estado_evento VARCHAR(20) NOT NULL DEFAULT 'ACTIVO',
    ADD COLUMN IF NOT EXISTS finalizado_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_eventos_estado
    ON public.eventos (estado_evento);
