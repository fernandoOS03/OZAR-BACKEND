-- ============================================================================
-- V2__scanner_sync_indexes.sql
-- Índices para acelerar sincronización delta paginada en tenants.
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_part_updated_at_id
    ON participantes (updated_at, id);

CREATE INDEX IF NOT EXISTS idx_escaneos_updated_part
    ON escaneos (updated_at, participante_id);
