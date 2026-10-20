-- ============================================================
-- V13__optimizacion_indices_y_constraints.sql
-- Optimización de índices y restricciones para esquemas de tenant:
-- 1. Soft-delete friendly unique index sobre nroDocumento
-- 2. Índice GIN optimizado con jsonb_path_ops para respuestas_dinamicas
-- 3. Restricción FK circular grupos.maestro_id deferrable
-- ============================================================

SET LOCAL lock_timeout = '5s';

-- 1. Soft-Delete vs Unique Index en participantes
DROP INDEX IF EXISTS uq_participantes_nro_documento;

CREATE UNIQUE INDEX IF NOT EXISTS uq_participantes_nro_documento
    ON participantes ((respuestas_dinamicas->>'nroDocumento'))
    WHERE (respuestas_dinamicas->>'nroDocumento') IS NOT NULL AND deleted_at IS NULL;

-- 2. Optimización del índice GIN con jsonb_path_ops
DROP INDEX IF EXISTS idx_part_respuestas_gin;

CREATE INDEX IF NOT EXISTS idx_part_respuestas_gin
    ON participantes USING GIN (respuestas_dinamicas jsonb_path_ops);

-- 3. FK Circular grupos.maestro_id -> participantes.id DEFERRABLE INITIALLY DEFERRED
ALTER TABLE grupos DROP CONSTRAINT IF EXISTS grupos_maestro_id_fkey;
ALTER TABLE grupos DROP CONSTRAINT IF EXISTS fk_grupos_maestro;

ALTER TABLE grupos ADD CONSTRAINT fk_grupos_maestro
    FOREIGN KEY (maestro_id) REFERENCES participantes(id)
    DEFERRABLE INITIALLY DEFERRED;
