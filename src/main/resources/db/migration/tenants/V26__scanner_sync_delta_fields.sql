ALTER TABLE beneficios
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT NOW();

ALTER TABLE escaneos
    ADD COLUMN IF NOT EXISTS device_id VARCHAR(120);

ALTER TABLE escaneos
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_beneficios_updated_at ON beneficios(updated_at);
CREATE INDEX IF NOT EXISTS idx_escaneos_updated_at ON escaneos(updated_at);
