-- ============================================================
-- V3__performance_indexes.sql
-- Índices de rendimiento para búsquedas JSONB y consultas frecuentes.
-- Se aplica automáticamente a cada tenant:
--   - Nuevos eventos: Flyway lo ejecuta tras el baseline de V1
--   - Eventos existentes: Se aplica en la primera petición al tenant
--     (vía TenantMigrationService.ensureTenantMigrated)
-- ============================================================

-- ── participantes: índice de expresión sobre nroDocumento ────────────────────
-- La query existsByNroDocumento() se ejecuta en cada registro.
-- Este índice la lleva de Seq Scan → Index Scan (de ~500ms a <1ms).
-- Complementa al índice único uq_participantes_nro_documento de V1
-- con un índice de expresión puro optimizado para lectura.
CREATE INDEX IF NOT EXISTS idx_part_nro_documento_expr
    ON participantes ((respuestas_dinamicas ->> 'nroDocumento'));

-- ── participantes: índice de expresión sobre email ───────────────────────────
CREATE INDEX IF NOT EXISTS idx_part_email_expr
    ON participantes ((respuestas_dinamicas ->> 'email'));

-- ── participantes: índice de expresión sobre pais (case-insensitive) ─────────
-- Usado por findByPaisIgnoreCase() y por los reportes de demografía.
CREATE INDEX IF NOT EXISTS idx_part_pais_lower
    ON participantes (LOWER(respuestas_dinamicas ->> 'pais'));

-- ── participantes: índice de expresión sobre nombres ─────────────────────────
-- Usado por findByNombres() en búsquedas admin.
CREATE INDEX IF NOT EXISTS idx_part_nombres_expr
    ON participantes ((respuestas_dinamicas ->> 'nombres'));

-- ── participantes: índice sobre fecha_registro como DATE ─────────────────────
-- ReportesService.agregarRegistrosPorDia() hace GROUP BY CAST(fecha_registro AS DATE).
-- Sin este índice, hace Seq Scan + sort completo de la tabla.
CREATE INDEX IF NOT EXISTS idx_part_fecha_registro_date
    ON participantes (CAST(fecha_registro AS DATE))
    WHERE fecha_registro IS NOT NULL;
