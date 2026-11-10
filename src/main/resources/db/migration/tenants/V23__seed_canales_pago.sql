-- V23__seed_canales_pago.sql
-- Registra automáticamente los canales de pago estándar (billeteras, bancos y cajas)
-- en esquemas existentes de tenants para selección rápida al registrar abonos.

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
