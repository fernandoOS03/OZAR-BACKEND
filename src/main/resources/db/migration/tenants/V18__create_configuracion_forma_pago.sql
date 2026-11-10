CREATE TABLE IF NOT EXISTS configuracion_forma_pago (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    metodo              VARCHAR(40) NOT NULL,
    activo              BOOLEAN NOT NULL DEFAULT true,
    titular             VARCHAR(150),
    nombre_banco        VARCHAR(100),
    numero_cuenta       VARCHAR(50),
    cci                 VARCHAR(50),
    telefono_billetera  VARCHAR(30),
    instrucciones       TEXT,
    qr_url              VARCHAR(500),
    actualizado_en      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_forma_pago_metodo UNIQUE (metodo)
);
