CREATE TABLE IF NOT EXISTS public.plantillas_campo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    llave VARCHAR(50) NOT NULL UNIQUE,
    etiqueta VARCHAR(150) NOT NULL,
    tipo VARCHAR(20) NOT NULL,
    icono VARCHAR(50) NOT NULL,
    requerido BOOLEAN NOT NULL DEFAULT true,
    opciones JSONB,
    reglas_validacion JSONB
);

-- Poblar campos sugeridos
INSERT INTO public.plantillas_campo (llave, etiqueta, tipo, icono, requerido, opciones, reglas_validacion) VALUES 
(
    'pais', 
    'País de residencia', 
    'SELECT', 
    'MapPin',
    true,
    '[]', 
    '{"dataSource": "COUNTRIES"}'
),
(
    'dni', 
    'DNI (Documento Nacional de Identidad)', 
    'TEXT', 
    'IdCard',
    true,
    NULL,
    '{"minLength": 8, "maxLength": 8, "pattern": "^[0-9]+$", "errorMessage": "El DNI debe tener exactamente 8 dígitos numéricos"}'
),
(
    'pasaporte', 
    'Pasaporte', 
    'TEXT', 
    'Plane',
    true,
    NULL,
    '{"minLength": 6, "maxLength": 20, "pattern": "^[A-Za-z0-9]+$", "errorMessage": "El pasaporte solo puede contener letras y números"}'
),
(
    'ce', 
    'Carné de Extranjería', 
    'TEXT', 
    'CreditCard',
    true,
    NULL,
    '{"minLength": 9, "maxLength": 9, "pattern": "^[0-9]+$", "errorMessage": "El Carné de Extranjería debe tener exactamente 9 dígitos numéricos"}'
)
ON CONFLICT (llave) DO NOTHING;
