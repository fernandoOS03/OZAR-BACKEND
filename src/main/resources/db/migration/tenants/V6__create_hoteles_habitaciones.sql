CREATE TABLE IF NOT EXISTS hoteles (
    id UUID PRIMARY KEY,
    nombre VARCHAR(255) NOT NULL,
    direccion VARCHAR(255),
    estrellas INTEGER
);

CREATE TABLE IF NOT EXISTS habitaciones (
    id UUID PRIMARY KEY,
    hotel_id UUID NOT NULL REFERENCES hoteles(id) ON DELETE CASCADE,
    numero VARCHAR(50) NOT NULL,
    tipo VARCHAR(50) NOT NULL,
    capacidad_max INTEGER NOT NULL,
    ocupacion_actual INTEGER NOT NULL DEFAULT 0,
    genero VARCHAR(20),
    edad_minima INTEGER,
    edad_maxima INTEGER,
    criterios_dinamicos JSONB
);

ALTER TABLE participantes ADD COLUMN IF NOT EXISTS habitacion_id UUID REFERENCES habitaciones(id) ON DELETE SET NULL;
