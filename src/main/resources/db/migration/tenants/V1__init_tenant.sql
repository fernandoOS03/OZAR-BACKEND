-- ============================================================================
-- V1__init_tenant.sql
-- Esquema aislado por evento (evt_*): estado consolidado y limpio.
-- Sin tablas obsoletas (staff, configuracion_forma_pago, plantillas_correo),
-- sin vistas sin uso ni semillas innecesarias.
-- ============================================================================

-- 1. Participantes
CREATE TABLE IF NOT EXISTS participantes (
    id                   UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    respuestas_dinamicas JSONB       DEFAULT '{}'::jsonb,
    codigo_viaje         VARCHAR(10),
    estado_general       VARCHAR(30),
    estado_pago          VARCHAR(30),
    estado_transporte    VARCHAR(30),
    estado_grupo         VARCHAR(30) DEFAULT 'PENDIENTE',
    estado_hospedaje     VARCHAR(30) DEFAULT 'PENDIENTE',
    categoria_tarifa     VARCHAR(30),
    fecha_registro       TIMESTAMP,
    grupo_id             UUID,
    habitacion_id        UUID,
    deleted_at           TIMESTAMP,
    created_at           TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMP   NOT NULL DEFAULT NOW()
);

-- 2. Grupos (con FK circular diferida hacia participantes)
CREATE TABLE IF NOT EXISTS grupos (
    id                  UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre              VARCHAR(100) NOT NULL,
    genero              VARCHAR(20)  NOT NULL,
    edad_minima         INTEGER      NOT NULL,
    edad_maxima         INTEGER      NOT NULL,
    capacidad_max       INTEGER      NOT NULL DEFAULT 5,
    criterios_dinamicos JSONB        DEFAULT '{}'::jsonb,
    maestro_id          UUID,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_grupos_maestro FOREIGN KEY (maestro_id) REFERENCES participantes(id) DEFERRABLE INITIALLY DEFERRED
);

ALTER TABLE participantes
    ADD CONSTRAINT fk_participantes_grupo FOREIGN KEY (grupo_id) REFERENCES grupos(id) ON DELETE SET NULL;

-- 3. Hoteles y Habitaciones
CREATE TABLE IF NOT EXISTS hoteles (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre     VARCHAR(255) NOT NULL,
    direccion  VARCHAR(255),
    created_at TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS habitaciones (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    hotel_id            UUID        NOT NULL REFERENCES hoteles(id) ON DELETE CASCADE,
    numero              VARCHAR(50) NOT NULL,
    tipo                VARCHAR(50),
    capacidad_max       INTEGER     NOT NULL,
    genero              VARCHAR(20),
    edad_minima         INTEGER,
    edad_maxima         INTEGER,
    criterios_dinamicos JSONB,
    created_at          TIMESTAMP   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_habitacion_numero_hotel UNIQUE (hotel_id, numero)
);

ALTER TABLE participantes
    ADD CONSTRAINT fk_participantes_habitacion FOREIGN KEY (habitacion_id) REFERENCES habitaciones(id) ON DELETE SET NULL;

-- 4. Campos dinámicos del formulario del evento
CREATE TABLE IF NOT EXISTS campos_formulario (
    id                UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    llave             VARCHAR(50)  NOT NULL,
    etiqueta          VARCHAR(150) NOT NULL,
    tipo              VARCHAR(20)  NOT NULL,
    requerido         BOOLEAN      NOT NULL DEFAULT FALSE,
    opciones          JSONB,
    orden             INT          NOT NULL DEFAULT 0,
    es_esencial       BOOLEAN      NOT NULL DEFAULT FALSE,
    reglas_validacion JSONB,
    CONSTRAINT uq_campos_formulario_llave UNIQUE (llave)
);

-- 5. Información de viaje del participante
CREATE TABLE IF NOT EXISTS informacion_viaje (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id    UUID         REFERENCES participantes(id) ON DELETE CASCADE,
    tipo_transporte    VARCHAR(20),
    empresa_transporte VARCHAR(60),
    nro_vuelo          VARCHAR(20),
    lugar_llegada      VARCHAR(100),
    fecha_llegada      TIMESTAMP,
    fecha_ida          TIMESTAMP,
    foto_boleto_url    TEXT,
    created_at         TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- 6. Configuración de tarifas dinámicas multi-moneda
CREATE TABLE IF NOT EXISTS configuracion_tarifa (
    id                   UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre               VARCHAR(100) NOT NULL DEFAULT 'Tarifa Base',
    es_tarifa_base       BOOLEAN      NOT NULL DEFAULT FALSE,
    prioridad            INTEGER      DEFAULT 0,
    precios              JSONB        NOT NULL DEFAULT '{}'::jsonb,
    reglas_condicionales JSONB        DEFAULT '[]'::jsonb,
    fecha_inicio         DATE,
    fecha_fin            DATE,
    descripcion          TEXT,
    CONSTRAINT chk_tarifa_fechas_coherentes CHECK (fecha_inicio IS NULL OR fecha_fin IS NULL OR fecha_inicio < fecha_fin)
);

-- 7. Cuenta de pago por participante
CREATE TABLE IF NOT EXISTS cuenta_pago (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id  UUID          REFERENCES participantes(id) ON DELETE CASCADE,
    tarifa_estimada  NUMERIC(12,2),
    tarifa_congelada NUMERIC(12,2),
    total_abonado    NUMERIC(12,2) NOT NULL DEFAULT 0,
    codigo_moneda    CHAR(3)       DEFAULT 'USD',
    estado_pago      VARCHAR(30),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMP     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_cuenta_pago_saldo
        CHECK (total_abonado >= 0 AND (tarifa_congelada IS NULL OR total_abonado <= tarifa_congelada * 1.01))
);

-- 8. Canales de pago (sembrados bajo demanda cuando pagos_activo = TRUE)
CREATE TABLE IF NOT EXISTS canal_pago (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    tipo       VARCHAR(40)  NOT NULL,
    nombre     VARCHAR(150) NOT NULL,
    activo     BOOLEAN      NOT NULL DEFAULT TRUE,
    es_default BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    deleted_at TIMESTAMP,
    CONSTRAINT chk_canal_pago_tipo CHECK (
        tipo IN ('EFECTIVO','TRANSFERENCIA_BANCARIA','BILLETERA_DIGITAL','TARJETA_POS','OTRO')
    ),
    CONSTRAINT uq_canal_pago_nombre_tipo UNIQUE (tipo, nombre)
);

-- 9. Transacciones de pago
CREATE TABLE IF NOT EXISTS transacciones (
    id                 UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    cuenta_pago_id     UUID          NOT NULL REFERENCES cuenta_pago(id) ON DELETE CASCADE,
    canal_pago_id      UUID          REFERENCES canal_pago(id) ON DELETE SET NULL,
    fecha_registro     TIMESTAMP     NOT NULL,
    monto              NUMERIC(12,2) NOT NULL CONSTRAINT chk_transaccion_monto_positivo CHECK (monto > 0),
    codigo_moneda      CHAR(3)       NOT NULL,
    tipo               VARCHAR(20)   NOT NULL DEFAULT 'ABONO'
                           CONSTRAINT chk_tipo_transaccion CHECK (tipo IN ('ABONO','DEVOLUCION','AJUSTE')),
    estado             VARCHAR(20)   NOT NULL DEFAULT 'ACTIVA'
                           CONSTRAINT chk_transaccion_estado CHECK (estado IN ('ACTIVA','ANULADA')),
    metodo_pago        VARCHAR(30),
    entidad_financiera VARCHAR(100),
    numero_operacion   VARCHAR(100),
    notas              TEXT,
    registrado_por     UUID
);

-- 10. Plantillas y logs de notificaciones
CREATE TABLE IF NOT EXISTS plantillas_notificacion (
    id                    UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tipo_disparador       VARCHAR(50) NOT NULL,
    canal_notificacion    VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
    activa                BOOLEAN     NOT NULL DEFAULT TRUE,
    asunto                TEXT,
    cuerpo_html           TEXT,
    incluir_resumen       BOOLEAN     NOT NULL DEFAULT FALSE,
    incluir_pautas        BOOLEAN     NOT NULL DEFAULT FALSE,
    texto_pautas          TEXT,
    adjuntar_boleto       BOOLEAN     NOT NULL DEFAULT FALSE,
    incluir_enlace_boleto BOOLEAN     NOT NULL DEFAULT TRUE,
    fecha_actualizacion   TIMESTAMP,
    CONSTRAINT uk_plantilla_disparador_canal UNIQUE (tipo_disparador, canal_notificacion)
);

CREATE TABLE IF NOT EXISTS log_notificaciones (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id UUID         NOT NULL REFERENCES participantes(id) ON DELETE CASCADE,
    tipo_disparador VARCHAR(50)  NOT NULL,
    canal           VARCHAR(30)  NOT NULL DEFAULT 'EMAIL',
    destinatario    VARCHAR(255) NOT NULL,
    estado_envio    VARCHAR(20)  NOT NULL DEFAULT 'PENDIENTE',
    intentos        INT          NOT NULL DEFAULT 1,
    error_detalle   TEXT,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMP
);

-- 11. Beneficios y Escaneos (Check-in / Acreditación: staff vive en public.staff)
CREATE TABLE IF NOT EXISTS beneficios (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre     VARCHAR(150) NOT NULL,
    orden      INT          NOT NULL DEFAULT 0,
    estado     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS escaneos (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id UUID         NOT NULL REFERENCES participantes(id) ON DELETE CASCADE,
    beneficio_id    UUID         NOT NULL REFERENCES beneficios(id) ON DELETE CASCADE,
    staff_id        UUID         REFERENCES public.staff(id) ON DELETE SET NULL,
    fecha_escaneo   TIMESTAMP    NOT NULL DEFAULT NOW(),
    estado          BOOLEAN      NOT NULL DEFAULT TRUE,
    device_id       VARCHAR(120),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_escaneo_participante_beneficio UNIQUE (participante_id, beneficio_id)
);

-- ============================================================================
-- Índices operacionales finales
-- ============================================================================

-- participantes
CREATE UNIQUE INDEX IF NOT EXISTS uq_participantes_nro_documento
    ON participantes ((respuestas_dinamicas->>'nroDocumento'))
    WHERE (respuestas_dinamicas->>'nroDocumento') IS NOT NULL AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_part_respuestas_gin
    ON participantes USING GIN (respuestas_dinamicas jsonb_path_ops);

CREATE INDEX IF NOT EXISTS idx_part_email_expr
    ON participantes ((respuestas_dinamicas->>'email'));

CREATE INDEX IF NOT EXISTS idx_part_pais_lower
    ON participantes (LOWER(respuestas_dinamicas->>'pais'));

CREATE INDEX IF NOT EXISTS idx_part_nombres_expr
    ON participantes ((respuestas_dinamicas->>'nombres'));

CREATE INDEX IF NOT EXISTS idx_part_fecha_registro_date
    ON participantes (CAST(fecha_registro AS DATE))
    WHERE fecha_registro IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_part_codigo_viaje
    ON participantes (codigo_viaje)
    WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_part_estado_created
    ON participantes (estado_general, created_at)
    WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_part_grupo
    ON participantes (grupo_id)
    WHERE grupo_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_part_habitacion
    ON participantes (habitacion_id)
    WHERE habitacion_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_part_estado_general
    ON participantes (estado_general);

CREATE INDEX IF NOT EXISTS idx_part_estado_pago
    ON participantes (estado_pago);

CREATE INDEX IF NOT EXISTS idx_part_estado_hospedaje
    ON participantes (estado_hospedaje);

CREATE INDEX IF NOT EXISTS idx_part_sin_grupo_v2
    ON participantes (id)
    WHERE grupo_id IS NULL AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_part_sin_habitacion_v2
    ON participantes (id)
    WHERE habitacion_id IS NULL AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_participantes_categoria_tarifa
    ON participantes (categoria_tarifa);

CREATE INDEX IF NOT EXISTS idx_participantes_categoria_estado
    ON participantes (categoria_tarifa, estado_pago);

CREATE INDEX IF NOT EXISTS idx_part_updated_at_id
    ON participantes (updated_at, id);

-- grupos y habitaciones
CREATE INDEX IF NOT EXISTS idx_grupos_maestro_id ON grupos (maestro_id);
CREATE INDEX IF NOT EXISTS idx_grupos_criterios ON grupos (genero, edad_minima, edad_maxima);
CREATE INDEX IF NOT EXISTS idx_hab_criterios ON habitaciones (genero, edad_minima, edad_maxima);

-- informacion_viaje
CREATE UNIQUE INDEX IF NOT EXISTS uq_info_viaje_participante ON informacion_viaje (participante_id);
CREATE INDEX IF NOT EXISTS idx_viaje_tipo_transporte ON informacion_viaje (tipo_transporte);
CREATE INDEX IF NOT EXISTS idx_viaje_fecha_llegada ON informacion_viaje (fecha_llegada) WHERE fecha_llegada IS NOT NULL;

-- configuracion_tarifa
CREATE INDEX IF NOT EXISTS idx_tarifa_vigencia ON configuracion_tarifa (fecha_inicio, fecha_fin);

-- cuenta_pago
CREATE UNIQUE INDEX IF NOT EXISTS uq_cuenta_pago_participante
    ON cuenta_pago (participante_id)
    WHERE participante_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_cuenta_estado ON cuenta_pago (estado_pago);

-- canal_pago
CREATE INDEX IF NOT EXISTS idx_canal_pago_tipo ON canal_pago (tipo);
CREATE INDEX IF NOT EXISTS idx_canal_pago_activo ON canal_pago (activo) WHERE activo = TRUE;

-- transacciones
CREATE UNIQUE INDEX IF NOT EXISTS uq_transaccion_operacion_canal
    ON transacciones (canal_pago_id, lower(numero_operacion))
    WHERE estado = 'ACTIVA' AND numero_operacion IS NOT NULL AND numero_operacion <> '';

CREATE INDEX IF NOT EXISTS idx_transacciones_cuenta_fecha ON transacciones (cuenta_pago_id, fecha_registro DESC);
CREATE INDEX IF NOT EXISTS idx_transacciones_cuenta_estado ON transacciones (cuenta_pago_id, estado);
CREATE INDEX IF NOT EXISTS idx_transacciones_canal ON transacciones (canal_pago_id) WHERE canal_pago_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_trans_fecha ON transacciones (fecha_registro DESC);
CREATE INDEX IF NOT EXISTS idx_trans_tipo ON transacciones (tipo);

-- log_notificaciones
CREATE INDEX IF NOT EXISTS idx_log_notificaciones_part ON log_notificaciones (participante_id);
CREATE INDEX IF NOT EXISTS idx_log_notificaciones_tipo_canal ON log_notificaciones (tipo_disparador, canal);
CREATE UNIQUE INDEX IF NOT EXISTS uq_notificacion_enviada
    ON log_notificaciones (participante_id, tipo_disparador, canal)
    WHERE estado_envio = 'ENVIADO';

-- beneficios y escaneos
CREATE INDEX IF NOT EXISTS idx_beneficios_orden ON beneficios (orden ASC);
CREATE INDEX IF NOT EXISTS idx_beneficios_updated_at ON beneficios (updated_at);
CREATE INDEX IF NOT EXISTS idx_escaneos_beneficio ON escaneos (beneficio_id);
CREATE INDEX IF NOT EXISTS idx_escaneos_staff ON escaneos (staff_id);
CREATE INDEX IF NOT EXISTS idx_escaneos_fecha ON escaneos (fecha_escaneo DESC);
CREATE INDEX IF NOT EXISTS idx_escaneos_updated_at ON escaneos (updated_at);
CREATE INDEX IF NOT EXISTS idx_escaneos_updated_part ON escaneos (updated_at, participante_id);
