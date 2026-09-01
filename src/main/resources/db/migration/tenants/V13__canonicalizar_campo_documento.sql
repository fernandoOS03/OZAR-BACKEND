-- ==========================================================
-- V13: Canonicalizar llave del campo compuesto DOCUMENTO
-- V12 renombró las llaves prefijadas del FormBuilder a su sufijo,
-- pero el campo tipo DOCUMENTO quedó con 'identidad' (sufijo de
-- 'key_..._documento_identidad'). El frontend espera la llave
-- canónica 'documentoIdentidad' para detectar la columna de
-- documento (sus respuestas viven en nroDocumento/tipoDocumento,
-- por lo que no es necesario rekey de datos).
-- ==========================================================

UPDATE campos_formulario
SET llave = 'documentoIdentidad'
WHERE tipo = 'DOCUMENTO'
  AND llave = 'identidad'
  AND NOT EXISTS (SELECT 1 FROM campos_formulario c WHERE c.llave = 'documentoIdentidad');