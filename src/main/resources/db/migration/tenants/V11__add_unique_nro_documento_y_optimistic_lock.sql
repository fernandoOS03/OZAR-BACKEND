-- ============================================================
-- V11: Índice único funcional sobre nroDocumento (JSONB)
--
-- Previene la condición de carrera (Race Condition) en el registro
-- de participantes: si dos peticiones concurrentes pasan el check
-- existsByNroDocumento() antes de que alguna guarde, la BD rechaza
-- la segunda inserción con una violación de unicidad.
--
-- La defensa en Java (DataIntegrityViolationException catch) convierte
-- ese error en un BadRequestException legible para el cliente.
-- ============================================================

CREATE UNIQUE INDEX IF NOT EXISTS uq_participantes_nro_documento
    ON participantes ((respuestas_dinamicas ->> 'nroDocumento'))
    WHERE respuestas_dinamicas ->> 'nroDocumento' IS NOT NULL;

-- ============================================================
-- V11: Columna version para Optimistic Locking en cuenta_pago
--
-- Previene Lost Update cuando dos pagos llegan simultáneamente:
-- el primer hilo que hace COMMIT actualiza version+1, el segundo
-- recibe OptimisticLockException al detectar que la versión cambió.
-- ============================================================

ALTER TABLE cuenta_pago
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
