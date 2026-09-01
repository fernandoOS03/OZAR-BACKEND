-- ==========================================================
-- V8: Normalizar campos esenciales del formulario dinámico
-- Contrato canónico de datos entre backend y frontend:
--  - Género con opciones UPPERCASE (FEMENINO/MASCULINO/PREFIERO_NO_DECIRLO)
--  - Tipo de documento como desplegable (DNI/CE/PASAPORTE)
--  - Marcadores de catálogo en reglas_validacion (dataSource)
-- ==========================================================

-- 1. Género: opciones canónicas en mayúsculas
UPDATE campos_formulario
SET opciones = '["FEMENINO","MASCULINO","PREFIERO_NO_DECIRLO"]'
WHERE llave = 'genero';

-- 2. Tipo de documento: desplegable con tipos canónicos
UPDATE campos_formulario
SET tipo = 'SELECT',
    opciones = '["DNI","CE","PASAPORTE"]',
    reglas_validacion = '{"dataSource":"TIPOS_DOCUMENTO"}'
WHERE llave = 'tipoDocumento';

-- 3. Número de documento: marcador de validación de documento
UPDATE campos_formulario
SET reglas_validacion = '{"dataSource":"DOCUMENTO"}'
WHERE llave = 'nroDocumento';

-- 4. País: desplegable alimentado por catálogo COUNTRIES
UPDATE campos_formulario
SET tipo = 'SELECT',
    opciones = '[]',
    reglas_validacion = '{"dataSource":"COUNTRIES"}'
WHERE llave = 'pais';
