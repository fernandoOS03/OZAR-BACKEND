-- V10__create_plantillas_correo.sql
-- Tabla de plantillas de correo configurables por evento.
-- Cada fila representa la configuración para un tipo de disparador (acción).

CREATE TABLE plantillas_correo (
    id                  UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tipo_disparador     VARCHAR(50) NOT NULL UNIQUE,  -- REGISTRO_INICIAL, CONFIRMACION_TRANSPORTE, etc.
    activa              BOOLEAN     NOT NULL DEFAULT true,
    asunto              TEXT        NOT NULL,
    cuerpo_html         TEXT        NOT NULL,
    incluir_resumen     BOOLEAN     NOT NULL DEFAULT false,
    incluir_pautas      BOOLEAN     NOT NULL DEFAULT false,
    texto_pautas        TEXT,
    fecha_actualizacion TIMESTAMP
);

-- Seed inicial con plantillas genéricas para los dos disparadores principales
INSERT INTO plantillas_correo (tipo_disparador, activa, asunto, cuerpo_html, incluir_resumen, incluir_pautas, texto_pautas)
VALUES
(
    'REGISTRO_INICIAL',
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
    false,
    false,
    null
),
(
    'CONFIRMACION_TRANSPORTE',
    true,
    'Confirmación de transporte — {{nombre_participante}}',
    '<div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; background-color: #f9f9f9; border-radius: 8px;">
  <h1 style="color: #1a1a2e;">¡Tu transporte ha sido registrado!</h1>
  <p>Hola, <strong>{{nombre_participante}}</strong>. Hemos recibido tu información de viaje para <strong>{{nombre_evento}}</strong>.</p>
  <p style="color: #888; font-size: 0.85em;">Si necesitas hacer cambios, usa tu código de viaje <strong>{{codigo_viaje}}</strong>.</p>
</div>',
    false,
    false,
    null
),
(
    'CONFIRMACION_FINAL',
    true,
    '¡Estás listo para el evento, {{nombre_participante}}!',
    '<div style="font-family: Arial, sans-serif; max-width: 600px; margin: auto; padding: 24px; background-color: #f9f9f9; border-radius: 8px;">
  <h1 style="color: #1a1a2e;">¡Todo en orden, {{nombre_participante}}!</h1>
  <p>Tu participación en <strong>{{nombre_evento}}</strong> ha sido completamente confirmada.</p>
  <p>Nos vemos pronto. ¡Prepárate!</p>
</div>',
    false,
    false,
    null
);
