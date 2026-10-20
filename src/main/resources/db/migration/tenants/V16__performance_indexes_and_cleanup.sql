-- ============================================================================
-- V16__performance_indexes_and_cleanup.sql
-- Optimización de índices y limpieza de objetos obsoletos en esquemas tenant
-- PERF-09, PERF-19 al PERF-24
-- ============================================================================

-- Índices de alto rendimiento para búsquedas y filtros comunes
CREATE INDEX IF NOT EXISTS idx_part_codigo_viaje ON participantes (codigo_viaje) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_grupos_maestro_id ON grupos (maestro_id);
CREATE INDEX IF NOT EXISTS idx_escaneos_staff ON escaneos (staff_id);
CREATE INDEX IF NOT EXISTS idx_part_estado_created ON participantes (estado_general, created_at) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_info_viaje_participante ON informacion_viaje (participante_id);
CREATE INDEX IF NOT EXISTS idx_part_sin_grupo_v2 ON participantes (id) WHERE grupo_id IS NULL AND deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_part_sin_habitacion_v2 ON participantes (id) WHERE habitacion_id IS NULL AND deleted_at IS NULL;

-- Eliminación de índices redundantes, obsoletos o no utilizados
DROP INDEX IF EXISTS idx_part_nro_documento_expr;
DROP INDEX IF EXISTS idx_hab_hotel;
DROP INDEX IF EXISTS idx_escaneos_participante;
DROP INDEX IF EXISTS idx_participantes_deleted_at;

-- Eliminación de vistas / vistas materializadas no utilizadas
DROP MATERIALIZED VIEW IF EXISTS mv_reporte_participantes;
DROP VIEW IF EXISTS v_ocupacion_habitaciones;
