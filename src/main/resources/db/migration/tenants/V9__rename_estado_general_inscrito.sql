-- ==========================================================
-- V9: Renombrar estado general PENDIENTE → INSCRITO
-- Semántica oficial del estado general del participante:
--   INSCRITO    → registrado, faltan obligaciones propias (pago/transporte)
--   CONFIRMADO  → obligaciones propias cumplidas, falta logística (grupo/hotel)
--   COMPLETADO  → todas las exigencias del evento cumplidas
-- Los estados de módulo (pago/transporte/grupo/hospedaje) conservan PENDIENTE.
-- ==========================================================

UPDATE participantes
SET estado_general = 'INSCRITO'
WHERE estado_general = 'PENDIENTE';
