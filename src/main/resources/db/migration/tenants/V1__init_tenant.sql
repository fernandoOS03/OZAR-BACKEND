-- ============================================================
-- V1__init_tenant.sql  (consolidado de V1→V19)
-- Estado final del schema de tenant a partir de 2026-09.
-- Se ejecuta UNA SOLA VEZ al crear un evento nuevo.
-- Los eventos existentes ya tienen su historial Flyway intacto.
-- ============================================================

-- ============================================================
-- participantes
-- ============================================================
CREATE TABLE IF NOT EXISTS participantes (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    respuestas_dinamicas JSONB       DEFAULT '{}',
    estado_pago         VARCHAR(30),
    estado_transporte   VARCHAR(30),
    estado_general      VARCHAR(30),
    estado_grupo        VARCHAR(30)  DEFAULT 'PENDIENTE',
    estado_hospedaje    VARCHAR(30)  DEFAULT 'PENDIENTE',
    categoria_tarifa    VARCHAR(30)  NOT NULL DEFAULT 'GENERAL',
    fecha_registro      TIMESTAMP,
    codigo_viaje        VARCHAR(5),
    grupo_id            UUID,          -- FK circular, se define después de grupos
    habitacion_id       UUID,          -- FK, se define después de habitaciones
    deleted_at          TIMESTAMP,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- ============================================================
-- grupos
-- ============================================================
CREATE TABLE IF NOT EXISTS grupos (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre              VARCHAR(100) NOT NULL,
    genero              VARCHAR(20)  NOT NULL,
    edad_minima         INTEGER      NOT NULL,
    edad_maxima         INTEGER      NOT NULL,
    capacidad_max       INTEGER      NOT NULL DEFAULT 5,
    criterios_dinamicos JSONB        DEFAULT '{}',
    maestro_id          UUID,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_grupos_maestro FOREIGN KEY (maestro_id) REFERENCES participantes(id) DEFERRABLE INITIALLY DEFERRED
);

-- FK circular participantes → grupos
DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_participantes_grupo') THEN
        ALTER TABLE participantes ADD CONSTRAINT fk_participantes_grupo FOREIGN KEY (grupo_id) REFERENCES grupos(id);
    END IF;
END $$;

-- ============================================================
-- hoteles
-- ============================================================
CREATE TABLE IF NOT EXISTS hoteles (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre      VARCHAR(255) NOT NULL,
    direccion   VARCHAR(255),
    created_at  TIMESTAMP   NOT NULL DEFAULT NOW()
);

-- ============================================================
-- habitaciones
-- ============================================================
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

-- FK participantes → habitaciones
DO $$ 
BEGIN 
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_participantes_habitacion') THEN
        ALTER TABLE participantes ADD CONSTRAINT fk_participantes_habitacion FOREIGN KEY (habitacion_id) REFERENCES habitaciones(id) ON DELETE SET NULL;
    END IF;
END $$;

-- ============================================================
-- informacion_viaje
-- ============================================================
CREATE TABLE IF NOT EXISTS informacion_viaje (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    participante_id     UUID        REFERENCES participantes(id),
    tipo_transporte     VARCHAR(20),
    empresa_transporte  VARCHAR(60),
    nro_vuelo           VARCHAR(20),
    lugar_llegada       VARCHAR(100),
    fecha_llegada       TIMESTAMP,
    fecha_ida           TIMESTAMP,
    foto_boleto_url     TEXT,
    created_at          TIMESTAMP   NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP   NOT NULL DEFAULT NOW()
);

-- ============================================================
-- cuenta_pago
-- ============================================================
CREATE TABLE IF NOT EXISTS cuenta_pago (
    id                  UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    tarifa_congelada    NUMERIC(12,2)   NOT NULL,
    total_abonado       NUMERIC(12,2)   NOT NULL DEFAULT 0,
    codigo_moneda       CHAR(3)         NOT NULL DEFAULT 'USD',
    estado_pago         VARCHAR(30),
    version             BIGINT          NOT NULL DEFAULT 0,
    participante_id     UUID            REFERENCES participantes(id),
    created_at          TIMESTAMP       NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_cuenta_pago_saldo
        CHECK (total_abonado >= 0 AND total_abonado <= tarifa_congelada * 1.01)
);

-- ============================================================
-- transacciones
-- ============================================================
CREATE TABLE IF NOT EXISTS transacciones (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    fecha_registro  TIMESTAMP       NOT NULL,
    monto           NUMERIC(12,2)   NOT NULL,
    codigo_moneda   CHAR(3)         NOT NULL,
    tipo            VARCHAR(20)     NOT NULL DEFAULT 'ABONO'
                        CONSTRAINT chk_tipo_transaccion CHECK (tipo IN ('ABONO','DEVOLUCION','AJUSTE')),
    notas           TEXT,
    cuenta_pago_id  UUID            REFERENCES cuenta_pago(id),
    CONSTRAINT chk_transaccion_monto_positivo CHECK (monto > 0)
);

-- ============================================================
-- configuracion_tarifa
-- ============================================================
CREATE TABLE IF NOT EXISTS configuracion_tarifa (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    monto           NUMERIC(12,2)   NOT NULL,
    fecha_inicio    DATE,
    fecha_fin       DATE,
    codigo_moneda   CHAR(3)         NOT NULL DEFAULT 'USD',
    categoria       VARCHAR(30)     NOT NULL DEFAULT 'GENERAL',
    descripcion     TEXT,
    CONSTRAINT chk_tarifa_fechas_coherentes CHECK (fecha_inicio < fecha_fin),
    CONSTRAINT uq_tarifa_categoria_periodo  UNIQUE (fecha_inicio, fecha_fin, categoria),
    CONSTRAINT chk_tarifa_monto_no_negativo CHECK (monto >= 0)
);

-- ============================================================
-- campos_formulario (con todas las columnas finales)
-- ============================================================
CREATE TABLE IF NOT EXISTS campos_formulario (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    llave               VARCHAR(50) NOT NULL,
    etiqueta            VARCHAR(150) NOT NULL,
    tipo                VARCHAR(20) NOT NULL,
    requerido           BOOLEAN     NOT NULL DEFAULT false,
    opciones            JSONB,
    orden               INT         NOT NULL DEFAULT 0,
    es_esencial         BOOLEAN     NOT NULL DEFAULT false,
    reglas_validacion   JSONB
);

-- ============================================================
-- plantillas_notificacion
-- ============================================================
CREATE TABLE IF NOT EXISTS plantillas_notificacion (
    id                    UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tipo_disparador       VARCHAR(50) NOT NULL,
    canal_notificacion    VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
    activa                BOOLEAN     NOT NULL DEFAULT true,
    asunto                TEXT        NOT NULL,
    cuerpo_html           TEXT        NOT NULL,
    incluir_resumen       BOOLEAN     NOT NULL DEFAULT false,
    incluir_pautas        BOOLEAN     NOT NULL DEFAULT false,
    texto_pautas          TEXT,
    adjuntar_boleto       BOOLEAN     NOT NULL DEFAULT false,
    incluir_enlace_boleto BOOLEAN     NOT NULL DEFAULT true,
    fecha_actualizacion   TIMESTAMP,
    CONSTRAINT uk_plantilla_disparador_canal UNIQUE (tipo_disparador, canal_notificacion)
);

-- Seed: plantillas genéricas iniciales
INSERT INTO plantillas_notificacion (tipo_disparador, canal_notificacion, activa, asunto, cuerpo_html, incluir_resumen, incluir_pautas, texto_pautas, adjuntar_boleto, incluir_enlace_boleto) VALUES
(
    'REGISTRO_INICIAL',
    'EMAIL',
    true,
    '¡Bienvenido al evento, {{nombre_participante}}!',
    '<div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; background-color: #f9f9f9; border-radius: 8px;">
  <h1 style="color: #1a1a2e;">¡Hola, {{nombre_participante}}!</h1>
  <p>Tu inscripción al evento <strong>{{nombre_evento}}</strong> ha sido registrada exitosamente.</p>
  <p>Tu <strong>Código de Viaje</strong> es: <span style="font-size: 1.4em; font-weight: bold; color: #e94560;">{{codigo_viaje}}</span></p>
  <p>Guarda este código, lo necesitarás para actualizar tu información de viaje.</p>
  <a href="{{url_actualizacion}}" style="display: inline-block; margin-top: 16px; padding: 12px 24px; background-color: #e94560; color: white; text-decoration: none; border-radius: 6px;">
    Actualizar mi información de viaje
  </a>
  <hr style="margin: 24px 0; border: none; border-top: 1px solid #ddd;" />
  <p style="color: #888; font-size: 0.85em;">Si tienes alguna duda, responde a este correo.</p>
</div>',
    false, false, null, false, true
),
(
    'CONFIRMACION_TRANSPORTE',
    'EMAIL',
    true,
    'Confirmación de transporte — {{nombre_participante}}',
    '<div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; background-color: #f9f9f9; border-radius: 8px;">
  <h1 style="color: #1a1a2e;">¡Tu transporte ha sido registrado!</h1>
  <p>Hola, <strong>{{nombre_participante}}</strong>. Hemos recibido tu información de viaje para <strong>{{nombre_evento}}</strong>.</p>
  <p style="color: #888; font-size: 0.85em;">Si necesitas hacer cambios, usa tu código de viaje <strong>{{codigo_viaje}}</strong>.</p>
</div>',
    false, false, null, false, true
),
(
    'CONFIRMACION_FINAL',
    'EMAIL',
    true,
    '¡Estás listo para el evento, {{nombre_participante}}!',
    '<div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; background-color: #f9f9f9; border-radius: 8px;">
  <h1 style="color: #1a1a2e;">¡Todo en orden, {{nombre_participante}}!</h1>
  <p>Tu participación en <strong>{{nombre_evento}}</strong> ha sido completamente confirmada.</p>
  <p>Nos vemos pronto. ¡Prepárate!</p>
</div>',
    false, false, null, false, true
) ON CONFLICT (tipo_disparador, canal_notificacion) DO NOTHING;

-- ============================================================
-- Índice único funcional: previene doble registro por documento
-- ============================================================
CREATE UNIQUE INDEX IF NOT EXISTS uq_participantes_nro_documento
    ON participantes ((respuestas_dinamicas->>'nroDocumento'))
    WHERE (respuestas_dinamicas->>'nroDocumento') IS NOT NULL AND deleted_at IS NULL;

-- ============================================================
-- Índices operacionales (OLTP)
-- ============================================================

-- participantes
CREATE INDEX IF NOT EXISTS idx_part_grupo         ON participantes(grupo_id)       WHERE grupo_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_part_habitacion    ON participantes(habitacion_id)  WHERE habitacion_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_part_estado_general ON participantes(estado_general);
CREATE INDEX IF NOT EXISTS idx_part_estado_pago   ON participantes(estado_pago);
CREATE INDEX IF NOT EXISTS idx_part_estado_hospedaje ON participantes(estado_hospedaje);
CREATE INDEX IF NOT EXISTS idx_part_respuestas_gin ON participantes USING GIN (respuestas_dinamicas jsonb_path_ops);
CREATE INDEX IF NOT EXISTS idx_part_sin_grupo     ON participantes(estado_grupo)     WHERE grupo_id IS NULL AND estado_general != 'BAJA';
CREATE INDEX IF NOT EXISTS idx_part_sin_habitacion ON participantes(estado_hospedaje) WHERE habitacion_id IS NULL AND estado_general != 'BAJA';
CREATE INDEX IF NOT EXISTS idx_participantes_categoria_tarifa ON participantes(categoria_tarifa);
CREATE INDEX IF NOT EXISTS idx_participantes_categoria_estado ON participantes(categoria_tarifa, estado_pago);

-- cuenta_pago
CREATE INDEX IF NOT EXISTS idx_cuenta_participante ON cuenta_pago(participante_id);
CREATE INDEX IF NOT EXISTS idx_cuenta_estado       ON cuenta_pago(estado_pago);

-- transacciones
CREATE INDEX IF NOT EXISTS idx_trans_cuenta ON transacciones(cuenta_pago_id);
CREATE INDEX IF NOT EXISTS idx_trans_fecha  ON transacciones(fecha_registro DESC);
CREATE INDEX IF NOT EXISTS idx_trans_tipo   ON transacciones(tipo);

-- configuracion_tarifa
CREATE INDEX IF NOT EXISTS idx_tarifa_vigencia  ON configuracion_tarifa(fecha_inicio, fecha_fin);
CREATE INDEX IF NOT EXISTS idx_tarifa_categoria ON configuracion_tarifa(categoria);

-- grupos
CREATE INDEX IF NOT EXISTS idx_grupos_criterios ON grupos(genero, edad_minima, edad_maxima);

-- habitaciones
CREATE INDEX IF NOT EXISTS idx_hab_hotel     ON habitaciones(hotel_id);
CREATE INDEX IF NOT EXISTS idx_hab_criterios ON habitaciones(genero, edad_minima, edad_maxima);

-- informacion_viaje
CREATE INDEX IF NOT EXISTS idx_viaje_participante    ON informacion_viaje(participante_id);
CREATE INDEX IF NOT EXISTS idx_viaje_tipo_transporte ON informacion_viaje(tipo_transporte);
CREATE INDEX IF NOT EXISTS idx_viaje_fecha_llegada   ON informacion_viaje(fecha_llegada) WHERE fecha_llegada IS NOT NULL;

-- ============================================================
-- Vista calculada de ocupación de habitaciones (reemplaza contador desnormalizado)
-- ============================================================
CREATE OR REPLACE VIEW v_ocupacion_habitaciones AS
SELECT
    h.id,
    h.hotel_id,
    h.numero,
    h.tipo,
    h.capacidad_max,
    h.genero,
    h.edad_minima,
    h.edad_maxima,
    COUNT(p.id)                         AS ocupacion_actual,
    h.capacidad_max - COUNT(p.id)       AS lugares_disponibles,
    CASE
        WHEN COUNT(p.id) >= h.capacidad_max THEN 'LLENA'
        WHEN COUNT(p.id) = 0               THEN 'DISPONIBLE'
        ELSE                                    'PARCIAL'
    END                                 AS estado_ocupacion,
    ROUND(
        COUNT(p.id)::NUMERIC / NULLIF(h.capacidad_max, 0) * 100,
        1
    )                                   AS porcentaje_ocupacion
FROM habitaciones h
LEFT JOIN participantes p ON p.habitacion_id = h.id
GROUP BY h.id;

COMMENT ON VIEW v_ocupacion_habitaciones IS
'Vista de ocupación en tiempo real. La ocupacion_actual se calcula
contando participantes.habitacion_id. Para asignar un participante
y prevenir overbooking, usar SELECT FOR UPDATE sobre la habitación
antes del UPDATE en participantes. No modificar directamente esta vista.';

-- ============================================================
-- Vista materializada analítica (OLAP) para reportería
-- ============================================================
CREATE MATERIALIZED VIEW IF NOT EXISTS mv_reporte_participantes AS
SELECT
    p.id                                            AS participante_id,
    p.codigo_viaje,
    p.respuestas_dinamicas->>'nombres'              AS nombres,
    p.respuestas_dinamicas->>'apellidos'            AS apellidos,
    p.respuestas_dinamicas->>'email'                AS email,
    p.respuestas_dinamicas->>'telefono'             AS telefono,
    p.respuestas_dinamicas->>'nroDocumento'         AS nro_documento,
    p.respuestas_dinamicas->>'tipoDocumento'        AS tipo_documento,
    p.respuestas_dinamicas->>'pais'                 AS pais,
    p.respuestas_dinamicas->>'ciudad'               AS ciudad,
    p.respuestas_dinamicas->>'genero'               AS genero,
    p.respuestas_dinamicas->>'talla_polo'           AS talla_polo,
    p.respuestas_dinamicas->>'alergias'             AS alergias,
    p.estado_general,
    p.estado_pago,
    p.estado_transporte,
    p.estado_grupo,
    p.estado_hospedaje,
    p.categoria_tarifa,
    p.fecha_registro,
    cp.tarifa_congelada,
    cp.total_abonado,
    COALESCE(cp.tarifa_congelada, 0)
        - COALESCE(cp.total_abonado, 0)             AS saldo_pendiente,
    cp.codigo_moneda,
    cp.estado_pago                                  AS estado_cuenta_pago,
    g.nombre                                        AS nombre_grupo,
    g.genero                                        AS genero_grupo,
    hot.nombre                                      AS nombre_hotel,
    hab.numero                                      AS numero_habitacion,
    hab.tipo                                        AS tipo_habitacion,
    iv.tipo_transporte,
    iv.empresa_transporte,
    iv.nro_vuelo,
    iv.lugar_llegada,
    iv.fecha_llegada,
    iv.fecha_ida,
    p.created_at,
    p.updated_at
FROM participantes p
LEFT JOIN cuenta_pago       cp  ON cp.participante_id = p.id
LEFT JOIN grupos             g  ON g.id = p.grupo_id
LEFT JOIN habitaciones      hab ON hab.id = p.habitacion_id
LEFT JOIN hoteles           hot ON hot.id = hab.hotel_id
LEFT JOIN informacion_viaje  iv ON iv.participante_id = p.id;

-- Índice único requerido para REFRESH CONCURRENTLY
CREATE UNIQUE INDEX IF NOT EXISTS idx_mv_participante_id   ON mv_reporte_participantes(participante_id);

-- Índices analíticos
CREATE INDEX IF NOT EXISTS idx_mv_estado_general  ON mv_reporte_participantes(estado_general);
CREATE INDEX IF NOT EXISTS idx_mv_pais            ON mv_reporte_participantes(pais);
CREATE INDEX IF NOT EXISTS idx_mv_categoria       ON mv_reporte_participantes(categoria_tarifa);
CREATE INDEX IF NOT EXISTS idx_mv_documento       ON mv_reporte_participantes(tipo_documento, nro_documento);
CREATE INDEX IF NOT EXISTS idx_mv_hotel_habitacion ON mv_reporte_participantes(nombre_hotel, numero_habitacion)
    WHERE nombre_hotel IS NOT NULL;

COMMENT ON MATERIALIZED VIEW mv_reporte_participantes IS
'Vista analítica aplanada para dashboards y exports.
Refresh: REFRESH MATERIALIZED VIEW CONCURRENTLY mv_reporte_participantes;
Latencia de datos según frecuencia de refresh — NO usar para OLTP.
Los campos JSONB extraídos aquí cubren las llaves canónicas del sistema.
Campos personalizados del evento requieren refresh del DDL de la vista.';
