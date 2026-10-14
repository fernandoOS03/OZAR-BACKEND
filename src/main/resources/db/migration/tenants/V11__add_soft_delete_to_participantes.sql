-- Retiro lógico: conserva el historial y evita que el participante vuelva a
-- aparecer en consultas JPA protegidas por @SQLRestriction.
ALTER TABLE participantes
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_participantes_deleted_at
    ON participantes (deleted_at)
    WHERE deleted_at IS NULL;
