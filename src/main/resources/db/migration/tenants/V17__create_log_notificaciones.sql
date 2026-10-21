CREATE TABLE IF NOT EXISTS log_notificaciones (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id     UUID            NOT NULL REFERENCES participantes(id) ON DELETE CASCADE,
    tipo_disparador     VARCHAR(50)     NOT NULL,
    canal               VARCHAR(30)     NOT NULL DEFAULT 'EMAIL',
    destinatario        VARCHAR(255)    NOT NULL,
    estado_envio        VARCHAR(20)     NOT NULL DEFAULT 'PENDIENTE',
    intentos            INT             NOT NULL DEFAULT 1,
    error_detalle       TEXT,
    created_at          TIMESTAMP       NOT NULL DEFAULT NOW(),
    sent_at             TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_log_notificaciones_part ON log_notificaciones(participante_id);
CREATE INDEX IF NOT EXISTS idx_log_notificaciones_tipo_canal ON log_notificaciones(tipo_disparador, canal);
CREATE UNIQUE INDEX IF NOT EXISTS uq_notificacion_enviada ON log_notificaciones (participante_id, tipo_disparador, canal) WHERE estado_envio = 'ENVIADO';
