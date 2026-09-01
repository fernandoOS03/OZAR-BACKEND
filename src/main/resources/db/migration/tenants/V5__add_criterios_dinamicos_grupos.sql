ALTER TABLE grupos
    ADD COLUMN IF NOT EXISTS criterios_dinamicos JSONB DEFAULT '{}';
