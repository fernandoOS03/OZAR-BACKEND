-- ============================================================================
-- V1__init_public.sql
-- Esquema master (public): tablas globales del sistema OZAR / Zendov.
-- Estado consolidado y limpio, sin tablas o columnas obsoletas.
-- ============================================================================

-- 1. Usuarios globales (organizadores y super admins)
CREATE TABLE IF NOT EXISTS public.usuarios (
    user_id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre           VARCHAR(100),
    apellidos        VARCHAR(100),
    email            VARCHAR(100) NOT NULL UNIQUE,
    password         VARCHAR(255) NOT NULL,
    rol              VARCHAR(30)  NOT NULL DEFAULT 'ORGANIZADOR'
                         CONSTRAINT chk_usuarios_rol CHECK (rol IN ('SUPER_ADMIN', 'ORGANIZADOR')),
    pais             VARCHAR(100),
    fecha_nacimiento DATE,
    genero           VARCHAR(20),
    estado           INTEGER,
    logo_url         VARCHAR(500),
    token_version    INT          NOT NULL DEFAULT 1,
    created_at       TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

-- 2. Catálogo global de eventos (cada evento posee su propio schema evt_*)
CREATE TABLE IF NOT EXISTS public.eventos (
    id             UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    slug           VARCHAR(100)  NOT NULL UNIQUE,
    nombre         VARCHAR(100)  NOT NULL,
    tenant_id      VARCHAR(100)  NOT NULL UNIQUE,
    activo         BOOLEAN       NOT NULL DEFAULT TRUE,
    estado_evento  VARCHAR(20)   NOT NULL DEFAULT 'ACTIVO',
    finalizado_at  TIMESTAMPTZ,
    organizador_id UUID          REFERENCES public.usuarios(user_id) ON DELETE SET NULL,
    banner_url     VARCHAR(1000),
    form_config    JSONB
);

CREATE INDEX IF NOT EXISTS idx_eventos_organizador
    ON public.eventos (organizador_id)
    WHERE organizador_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_eventos_tenant_activo
    ON public.eventos (tenant_id, activo);

CREATE INDEX IF NOT EXISTS idx_eventos_activo
    ON public.eventos (activo)
    WHERE activo = TRUE;

CREATE INDEX IF NOT EXISTS idx_eventos_estado
    ON public.eventos (estado_evento);

-- 3. Configuración modular de cada evento (única fuente de verdad de módulos activos)
CREATE TABLE IF NOT EXISTS public.event_configurations (
    id                    UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    evento_id             UUID        NOT NULL UNIQUE REFERENCES public.eventos(id) ON DELETE CASCADE,
    pagos_activo          BOOLEAN     NOT NULL DEFAULT FALSE,
    viajes_activo         BOOLEAN     NOT NULL DEFAULT FALSE,
    hoteles_activo        BOOLEAN     NOT NULL DEFAULT FALSE,
    grupos_activo         BOOLEAN     NOT NULL DEFAULT FALSE,
    fotochecks_activo     BOOLEAN     NOT NULL DEFAULT FALSE,
    boletos_activo        BOOLEAN     NOT NULL DEFAULT FALSE,
    notificaciones_activo BOOLEAN     NOT NULL DEFAULT FALSE,
    checkin_activo        BOOLEAN     NOT NULL DEFAULT FALSE,
    fotocheck_config      JSONB
                              CONSTRAINT event_configurations_fotocheck_config_object_chk
                              CHECK (fotocheck_config IS NULL OR jsonb_typeof(fotocheck_config) = 'object'),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 4. Plantillas sugeridas de campos dinámicos para formularios
CREATE TABLE IF NOT EXISTS public.plantillas_campo (
    id                UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    llave             VARCHAR(50)  NOT NULL UNIQUE,
    etiqueta          VARCHAR(150) NOT NULL,
    tipo              VARCHAR(20)  NOT NULL,
    icono             VARCHAR(50)  NOT NULL,
    requerido         BOOLEAN      NOT NULL DEFAULT TRUE,
    modulo            VARCHAR(20)  NOT NULL,
    orden             INT          NOT NULL DEFAULT 0,
    opciones          JSONB,
    reglas_validacion JSONB
);

CREATE INDEX IF NOT EXISTS idx_plantillas_campo_modulo_orden
    ON public.plantillas_campo (modulo, orden ASC);

INSERT INTO public.plantillas_campo (llave, etiqueta, tipo, icono, requerido, modulo, orden, opciones, reglas_validacion) VALUES
    -- Módulo GENERAL (orden 1..9)
    ('pais', 'País de residencia', 'SELECT', 'MapPin', true, 'GENERAL', 1, '[]'::jsonb, '{"dataSource": "COUNTRIES"}'::jsonb),
    ('documento', 'Documento de Identidad', 'DOCUMENTO', 'IdCard', true, 'GENERAL', 2, NULL, '{"dataSource": "DOCUMENTO", "tiposPermitidos": ["DNI","CE","PASAPORTE"]}'::jsonb),
    ('genero', 'Género', 'SELECT', 'Users', true, 'GENERAL', 3, '["FEMENINO","MASCULINO","PREFIERO_NO_DECIRLO"]'::jsonb, NULL),
    ('ciudad', 'Ciudad de origen', 'TEXT', 'MapPin', false, 'GENERAL', 4, NULL, NULL),
    ('talla_polo', 'Talla de polo', 'SELECT', 'Shirt', false, 'GENERAL', 5, '["S","M","L","XL","XXL"]'::jsonb, NULL),
    ('preferencias_alimentarias', 'Preferencias alimentarias', 'CHECKBOX', 'Utensils', false, 'GENERAL', 6, '["Sin restricciones","Vegetariano","Vegano","Sin gluten","Otro"]'::jsonb, NULL),
    ('alergias', '¿Tienes alergias o condiciones médicas?', 'PARAGRAPH', 'HeartPulse', false, 'GENERAL', 7, NULL, NULL),
    ('autorizacion_fotos', '¿Autorizas el uso de fotos y videos?', 'RADIO', 'Camera', false, 'GENERAL', 8, '["SI","NO"]'::jsonb, NULL),
    ('como_te_enteraste', '¿Cómo te enteraste del evento?', 'SELECT', 'Megaphone', false, 'GENERAL', 9, '["Redes sociales","Un amigo","Iglesia","Correo electrónico","Otro"]'::jsonb, NULL),

    -- Módulo VIAJES (orden 1..7)
    ('medio_transporte', 'Medio de transporte', 'SELECT', 'Plane', true, 'VIAJES', 1, '["AEREO","TERRESTRE","INDEPENDIENTE"]'::jsonb, NULL),
    ('empresa_transporte', 'Empresa de transporte', 'TEXT', 'Bus', false, 'VIAJES', 2, NULL, NULL),
    ('nro_vuelo', 'Número de vuelo', 'TEXT', 'Ticket', false, 'VIAJES', 3, NULL, NULL),
    ('lugar_llegada', 'Lugar de llegada', 'TEXT', 'MapPin', false, 'VIAJES', 4, NULL, NULL),
    ('fecha_llegada', 'Fecha de llegada', 'DATETIME', 'CalendarCheck', false, 'VIAJES', 5, NULL, NULL),
    ('fecha_ida', 'Fecha de retorno', 'DATETIME', 'CalendarArrowUp', false, 'VIAJES', 6, NULL, NULL),
    ('comprobante_pasaje', 'Comprobante de pasaje (opcional)', 'FILE', 'Paperclip', false, 'VIAJES', 7, NULL, NULL)
ON CONFLICT (llave) DO NOTHING;

-- 5. Staff autorizado para escaneo / check-in por evento
CREATE TABLE IF NOT EXISTS public.staff (
    id                  UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    documento_identidad VARCHAR(50)  NOT NULL,
    pin_acceso          VARCHAR(255) NOT NULL,
    nombre_completo     VARCHAR(150) NOT NULL,
    evento_id           UUID         NOT NULL REFERENCES public.eventos(id) ON DELETE CASCADE,
    estado_activo       BOOLEAN      NOT NULL DEFAULT TRUE,
    token_version       INT          NOT NULL DEFAULT 1,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_staff_documento_evento UNIQUE (documento_identidad, evento_id)
);

CREATE INDEX IF NOT EXISTS idx_staff_evento_activo
    ON public.staff (evento_id, estado_activo);

-- 6. Trabajos asíncronos de exportación de fotochecks en PDF
CREATE TABLE IF NOT EXISTS public.badge_export_jobs (
    id                     UUID         PRIMARY KEY,
    event_id               UUID         NOT NULL REFERENCES public.eventos(id) ON DELETE CASCADE,
    tenant_id              VARCHAR(100) NOT NULL,
    status                 VARCHAR(30)  NOT NULL,
    total_participants     INT          NOT NULL DEFAULT 0,
    processed_participants INT          NOT NULL DEFAULT 0,
    download_url           TEXT,
    error_message          TEXT,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at           TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_badge_export_jobs_event_tenant
    ON public.badge_export_jobs (event_id, tenant_id, status);

CREATE INDEX IF NOT EXISTS idx_badge_export_jobs_created_at
    ON public.badge_export_jobs (created_at);

-- 7. Denylist persistente de JWT revocados
CREATE TABLE IF NOT EXISTS public.jwt_revoked_tokens (
    jti        VARCHAR(128) PRIMARY KEY,
    expires_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_jwt_revoked_tokens_expiry
    ON public.jwt_revoked_tokens (expires_at);

-- 8. Ventanas atómicas de rate limiting para autenticación y uploads
CREATE TABLE IF NOT EXISTS public.auth_login_rate_limits (
    rate_limit_key    TEXT        PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    attempts          INTEGER     NOT NULL CHECK (attempts > 0)
);

CREATE INDEX IF NOT EXISTS idx_auth_login_rate_limits_window
    ON public.auth_login_rate_limits (window_started_at);
