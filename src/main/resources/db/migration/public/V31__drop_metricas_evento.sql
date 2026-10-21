-- ============================================================================
-- V31__drop_metricas_evento.sql
-- Eliminación de tabla sin uso metricas_evento en esquema public (PERF-24)
-- ============================================================================

DROP TABLE IF EXISTS public.metricas_evento;
