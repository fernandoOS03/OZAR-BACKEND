-- V1__init_tenant.sql
-- Este script se ejecuta al crear un nuevo Evento.
-- Genera las tablas aisladas para ese evento en su propio schema.

-- ============================================================
-- Participantes
-- ============================================================
CREATE TABLE participantes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    respuestas_dinamicas JSONB DEFAULT '{}',
    estado_pago VARCHAR(30),
    estado_transporte VARCHAR(30),
    estado_general VARCHAR(30),
    fecha_registro TIMESTAMP,
    codigo_viaje VARCHAR(5),
    grupo_id UUID  -- FK se agrega después de crear la tabla grupos
);

-- ============================================================
-- Información de Viaje
-- ============================================================
CREATE TABLE informacion_viaje (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id UUID REFERENCES participantes(id),
    tipo_transporte VARCHAR(20),
    empresa_transporte VARCHAR(60),
    nro_vuelo VARCHAR(20),
    lugar_llegada VARCHAR(100),
    fecha_llegada TIMESTAMP,
    fecha_ida TIMESTAMP,
    foto_boleto_url TEXT
);

-- ============================================================
-- Cuentas de Pago
-- ============================================================
CREATE TABLE cuenta_pago (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tarifa_congelada DOUBLE PRECISION,
    total_abonado DOUBLE PRECISION,
    moneda_congelada VARCHAR(20),
    estado_pago VARCHAR(30),
    participante_id UUID REFERENCES participantes(id)
);

-- ============================================================
-- Transacciones
-- ============================================================
CREATE TABLE transacciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    fecha_registro TIMESTAMP NOT NULL,
    monto DOUBLE PRECISION,
    tipo_moneda VARCHAR(20),
    cuenta_pago_id UUID REFERENCES cuenta_pago(id)
);

-- ============================================================
-- Grupos
-- ============================================================
CREATE TABLE grupos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre VARCHAR(100) NOT NULL,
    genero VARCHAR(20) NOT NULL,
    edad_minima INTEGER NOT NULL,
    edad_maxima INTEGER NOT NULL,
    capacidad_max INTEGER NOT NULL DEFAULT 5,
    maestro_id UUID REFERENCES participantes(id)
);

-- FK circular: participantes -> grupos
ALTER TABLE participantes ADD CONSTRAINT fk_participantes_grupo 
    FOREIGN KEY (grupo_id) REFERENCES grupos(id);

-- ============================================================
-- Configuración de Tarifa (por evento, no global)
-- ============================================================
CREATE TABLE configuracion_tarifa (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    monto DOUBLE PRECISION,
    fecha_inicio DATE,
    fecha_fin DATE,
    moneda VARCHAR(20)
);

-- ============================================================
-- Campos del Formulario Dinámico (sin evento_id, el schema es el evento)
-- ============================================================
CREATE TABLE campos_formulario (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    llave VARCHAR(50) NOT NULL,
    etiqueta VARCHAR(150) NOT NULL,
    tipo VARCHAR(20) NOT NULL,
    requerido BOOLEAN NOT NULL DEFAULT false,
    opciones JSONB,
    orden INT NOT NULL DEFAULT 0,
    es_esencial BOOLEAN NOT NULL DEFAULT false
);
