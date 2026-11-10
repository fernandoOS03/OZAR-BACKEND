-- V20__create_canal_pago.sql
-- Crea la tabla canal_pago con semillas desde configuracion_forma_pago existente.
-- Añade FK nullable canal_pago_id a transacciones (retrocompatible).
-- NO modifica ni elimina configuracion_forma_pago ni metodo_pago existente.

-- ============================================================
-- TABLA: canal_pago
-- Reemplaza el rol de configuracion_forma_pago como catálogo dinámico.
-- Permite múltiples entidades bajo el mismo tipo (BCP + Scotiabank = TRANSFERENCIA_BANCARIA).
-- ============================================================
CREATE TABLE IF NOT EXISTS canal_pago (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    tipo                VARCHAR(40)     NOT NULL,
    nombre              VARCHAR(150)    NOT NULL,
    activo              BOOLEAN         NOT NULL DEFAULT true,
    es_default          BOOLEAN         NOT NULL DEFAULT false,
    titular             VARCHAR(150),
    nombre_banco        VARCHAR(150),
    numero_cuenta       VARCHAR(60),
    cci                 VARCHAR(60),
    telefono_billetera  VARCHAR(30),
    instrucciones       TEXT,
    qr_url              VARCHAR(500),
    created_at          TIMESTAMP       NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP       NOT NULL DEFAULT NOW(),
    deleted_at          TIMESTAMP,
    CONSTRAINT chk_canal_pago_tipo CHECK (
        tipo IN ('EFECTIVO','TRANSFERENCIA_BANCARIA','BILLETERA_DIGITAL','TARJETA_POS','OTRO')
    ),
    CONSTRAINT uq_canal_pago_nombre_tipo UNIQUE (tipo, nombre)
);

-- ============================================================
-- SEMILLA: migrar datos existentes de configuracion_forma_pago
-- Se mapea MetodoPagoEnum → TipoMetodoPago.
-- ============================================================
INSERT INTO canal_pago (tipo, nombre, activo, es_default, titular, nombre_banco,
                        numero_cuenta, cci, telefono_billetera, instrucciones, qr_url, updated_at)
SELECT
    CASE cfp.metodo
        WHEN 'EFECTIVO'               THEN 'EFECTIVO'
        WHEN 'TRANSFERENCIA_BANCARIA' THEN 'TRANSFERENCIA_BANCARIA'
        WHEN 'BILLETERA_DIGITAL'      THEN 'BILLETERA_DIGITAL'
        ELSE                               'OTRO'
    END                                     AS tipo,
    CASE cfp.metodo
        WHEN 'EFECTIVO'               THEN 'Efectivo'
        WHEN 'TRANSFERENCIA_BANCARIA' THEN COALESCE(cfp.nombre_banco, 'Transferencia Bancaria')
        WHEN 'BILLETERA_DIGITAL'      THEN 'Billetera Digital'
        ELSE                               cfp.metodo
    END                                     AS nombre,
    cfp.activo,
    true                                    AS es_default,
    cfp.titular,
    cfp.nombre_banco,
    cfp.numero_cuenta,
    cfp.cci,
    cfp.telefono_billetera,
    cfp.instrucciones,
    cfp.qr_url,
    COALESCE(cfp.actualizado_en, NOW())     AS updated_at
FROM configuracion_forma_pago cfp
WHERE cfp.metodo NOT IN ('TARJETA_CREDITO', 'TARJETA_DEBITO')
ON CONFLICT (tipo, nombre) DO NOTHING;

-- ============================================================
-- SEMILLA: canales estándar activos por defecto
-- Lista automática de billeteras, bancos y cajas para selección
-- rápida de canal y medio de pago.
-- ============================================================
INSERT INTO canal_pago (tipo, nombre, activo, es_default)
VALUES
    ('EFECTIVO',              'Efectivo', true, true),

    -- Billeteras Digitales
    ('BILLETERA_DIGITAL',     'Yape',     true, false),
    ('BILLETERA_DIGITAL',     'Plin',     true, false),
    ('BILLETERA_DIGITAL',     'Bim',      true, false),
    ('BILLETERA_DIGITAL',     'Agora PAY',true, false),
    ('BILLETERA_DIGITAL',     'Tunki',    true, false),
    ('BILLETERA_DIGITAL',     'Ligo',     true, false),
    ('BILLETERA_DIGITAL',     'Prex',     true, false),
    ('BILLETERA_DIGITAL',     'IzipayYa', true, false),

    -- Bancos (Transferencia Bancaria)
    ('TRANSFERENCIA_BANCARIA', 'BCP',                true, false),
    ('TRANSFERENCIA_BANCARIA', 'BBVA',               true, false),
    ('TRANSFERENCIA_BANCARIA', 'Interbank',          true, false),
    ('TRANSFERENCIA_BANCARIA', 'Scotiabank',         true, false),
    ('TRANSFERENCIA_BANCARIA', 'BanBif',             true, false),
    ('TRANSFERENCIA_BANCARIA', 'Mibanco',            true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco Pichincha',    true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco Santander',    true, false),
    ('TRANSFERENCIA_BANCARIA', 'Compartamos Banco',  true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco GNB',          true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco Falabella',    true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco Ripley',       true, false),
    ('TRANSFERENCIA_BANCARIA', 'Alfin Banco',        true, false),
    ('TRANSFERENCIA_BANCARIA', 'Bancom',             true, false),
    ('TRANSFERENCIA_BANCARIA', 'Citibank',           true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco de Comercio',  true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco de la Nación', true, false),
    ('TRANSFERENCIA_BANCARIA', 'Banco BCI',          true, false),
    ('TRANSFERENCIA_BANCARIA', 'ICBC',               true, false),

    -- Cajas de Ahorro y Crédito (Transferencia Bancaria)
    ('TRANSFERENCIA_BANCARIA', 'Caja Arequipa',             true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Huancayo',              true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Cusco',                 true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Piura',                 true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Trujillo',              true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Ica',                   true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Tacna',                 true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Metropolitana de Lima', true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Maynas',                true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Paita',                 true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja del Santa',             true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Los Andes',             true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Prymera',               true, false),
    ('TRANSFERENCIA_BANCARIA', 'Caja Incasur',               true, false)
ON CONFLICT (tipo, nombre) DO NOTHING;

-- ============================================================
-- FK en transacciones: canal_pago_id (nullable, retrocompatible)
-- ============================================================
ALTER TABLE transacciones
    ADD COLUMN IF NOT EXISTS canal_pago_id UUID
        REFERENCES canal_pago(id) ON DELETE SET NULL;

-- Índice para la FK y para filtros por canal en reportes
CREATE INDEX IF NOT EXISTS idx_transacciones_canal ON transacciones(canal_pago_id)
    WHERE canal_pago_id IS NOT NULL;

-- Índices operacionales canal_pago
CREATE INDEX IF NOT EXISTS idx_canal_pago_tipo   ON canal_pago(tipo);
CREATE INDEX IF NOT EXISTS idx_canal_pago_activo ON canal_pago(activo) WHERE activo = true;
