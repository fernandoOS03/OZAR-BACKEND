-- ==========================================================
-- V5: Plantillas agrupadas por módulo + nuevas sugerencias
--  - modulo VARCHAR(20): GENERAL o VIAJES (filtro en GET /api/v1/plantillas-campo?modulo=)
--  - Plantillas de datos personales (GENERAL)
--  - Paquete de preguntas de transporte (VIAJES)
-- ==========================================================

ALTER TABLE public.plantillas_campo ADD COLUMN IF NOT EXISTS modulo VARCHAR(20);

-- -------- Plantillas GENERAL --------
INSERT INTO public.plantillas_campo (llave, etiqueta, tipo, icono, requerido, opciones, reglas_validacion, modulo) VALUES 
(
    'genero',
    'Género',
    'RADIO',
    'Users',
    true,
    '["FEMENINO","MASCULINO","PREFIERO_NO_DECIRLO"]',
    NULL,
    'GENERAL'
),
(
    'documento',
    'Documento de Identidad',
    'DOCUMENTO',
    'IdCard',
    true,
    NULL,
    '{"dataSource": "DOCUMENTO", "tiposPermitidos": ["DNI","CE","PASAPORTE"]}',
    'GENERAL'
),
(
    'ciudad',
    'Ciudad de origen',
    'TEXT',
    'MapPin',
    false,
    NULL,
    NULL,
    'GENERAL'
),
(
    'alergias',
    '¿Tienes alergias o condiciones médicas?',
    'PARAGRAPH',
    'HeartPulse',
    false,
    NULL,
    NULL,
    'GENERAL'
),
(
    'preferencias_alimentarias',
    'Preferencias alimentarias',
    'CHECKBOX',
    'Utensils',
    false,
    '["Sin restricciones","Vegetariano","Vegano","Sin gluten","Otro"]',
    NULL,
    'GENERAL'
),
(
    'talla_polo',
    'Talla de polo',
    'SELECT',
    'Shirt',
    false,
    '["S","M","L","XL","XXL"]',
    NULL,
    'GENERAL'
),
(
    'autorizacion_fotos',
    '¿Autorizas el uso de fotos y videos?',
    'RADIO',
    'Camera',
    false,
    '["SI","NO"]',
    NULL,
    'GENERAL'
),
(
    'como_te_enteraste',
    '¿Cómo te enteraste del evento?',
    'SELECT',
    'Megaphone',
    false,
    '["Redes sociales","Un amigo","Iglesia","Correo electrónico","Otro"]',
    NULL,
    'GENERAL'
)
ON CONFLICT (llave) DO NOTHING;

-- -------- Paquete de preguntas VIAJES (transporte) --------
INSERT INTO public.plantillas_campo (llave, etiqueta, tipo, icono, requerido, opciones, reglas_validacion, modulo) VALUES 
(
    'medio_transporte',
    'Medio de transporte',
    'SELECT',
    'Plane',
    true,
    '["AEREO","TERRESTRE","INDEPENDIENTE"]',
    NULL,
    'VIAJES'
),
(
    'empresa_transporte',
    'Empresa de transporte',
    'TEXT',
    'Bus',
    false,
    NULL,
    NULL,
    'VIAJES'
),
(
    'nro_vuelo',
    'Número de vuelo',
    'TEXT',
    'Ticket',
    false,
    NULL,
    NULL,
    'VIAJES'
),
(
    'lugar_llegada',
    'Lugar de llegada',
    'TEXT',
    'MapPin',
    false,
    NULL,
    NULL,
    'VIAJES'
),
(
    'fecha_llegada',
    'Fecha de llegada',
    'DATETIME',
    'CalendarCheck',
    false,
    NULL,
    NULL,
    'VIAJES'
),
(
    'fecha_ida',
    'Fecha de retorno',
    'DATETIME',
    'CalendarArrowUp',
    false,
    NULL,
    NULL,
    'VIAJES'
),
(
    'comprobante_pasaje',
    'Comprobante de pasaje (opcional)',
    'FILE',
    'Paperclip',
    false,
    NULL,
    NULL,
    'VIAJES'
)
ON CONFLICT (llave) DO NOTHING;
