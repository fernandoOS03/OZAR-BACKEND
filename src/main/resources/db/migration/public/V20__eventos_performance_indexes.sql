-- ============================================================
-- V20__eventos_performance_indexes.sql
-- Índices de rendimiento para la tabla pública de eventos.
-- ============================================================

-- Índice parcial: findByActivoTrue() solo lee eventos activos.
-- Sin índice → Seq Scan de la tabla completa incluyendo eventos eliminados.
CREATE INDEX IF NOT EXISTS idx_eventos_activo
    ON public.eventos (activo)
    WHERE activo = TRUE;

-- Índice sobre tenant_id: TenantFilter hace findByTenantId() en cada request autenticado.
-- Esta es la query más ejecutada del sistema; debe ser un Index Scan puro.
CREATE UNIQUE INDEX IF NOT EXISTS idx_eventos_tenant_id
    ON public.eventos (tenant_id);

-- Índice sobre slug: findBySlug() en TenantFilter (fallback cuando X-Tenant-ID es un slug).
-- Ya existe UNIQUE en el DDL → el índice está implícito, pero lo declaramos explícitamente
-- por si el UNIQUE fue creado sin nombre predecible en alguna versión anterior.
CREATE UNIQUE INDEX IF NOT EXISTS idx_eventos_slug
    ON public.eventos (slug);
