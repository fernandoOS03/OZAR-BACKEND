CREATE TABLE IF NOT EXISTS campos_formulario (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    llave VARCHAR(50) NOT NULL,
    etiqueta VARCHAR(150) NOT NULL,
    tipo VARCHAR(20) NOT NULL,
    requerido BOOLEAN NOT NULL DEFAULT false,
    opciones JSONB,
    orden INT NOT NULL DEFAULT 0,
    es_esencial BOOLEAN NOT NULL DEFAULT false
);

ALTER TABLE campos_formulario ADD COLUMN IF NOT EXISTS reglas_validacion JSONB;
