-- ============================================================
-- V19__create_metricas_evento.sql
-- Tabla de métricas consolidadas por evento para el SUPER_ADMIN.
-- Permite dashboards globales sin queries cross-schema ni UNION ALL dinámicos.
-- Actualizada por el servicio de aplicación tras operaciones críticas
-- (inscripción, cambio de estado, escaneo).
-- ============================================================

CREATE TABLE IF NOT EXISTS public.metricas_evento (
    evento_id           UUID            PRIMARY KEY
                                        REFERENCES public.eventos(id) ON DELETE CASCADE,
    total_inscritos     INTEGER         NOT NULL DEFAULT 0,
    total_confirmados   INTEGER         NOT NULL DEFAULT 0,
    total_completados   INTEGER         NOT NULL DEFAULT 0,
    total_con_pago      INTEGER         NOT NULL DEFAULT 0,  -- al menos 1 abono registrado
    monto_registrado    NUMERIC(14, 2)  NOT NULL DEFAULT 0,  -- suma de todos los abonos
    total_escaneos      INTEGER         NOT NULL DEFAULT 0,  -- escaneos QR realizados
    actualizado_en      TIMESTAMP       NOT NULL DEFAULT NOW(),

    -- Guardia: los contadores nunca pueden ser negativos
    CONSTRAINT chk_metricas_no_negativos CHECK (
        total_inscritos   >= 0 AND
        total_confirmados >= 0 AND
        total_completados >= 0 AND
        total_con_pago    >= 0 AND
        monto_registrado  >= 0 AND
        total_escaneos    >= 0
    ),
    -- Guardia: los derivados no pueden superar al total base
    CONSTRAINT chk_metricas_coherencia CHECK (
        total_confirmados <= total_inscritos AND
        total_completados <= total_confirmados
    )
);

COMMENT ON TABLE public.metricas_evento IS
'Resumen de métricas por evento. Actualizado por la capa de servicio.
No usar triggers automáticos — las actualizaciones son responsabilidad
de EventoMetricasService. Usar REFRESH manual o batch para sincronización.';

-- Seed inicial: inicializar métricas en 0 para todos los eventos existentes
INSERT INTO public.metricas_evento (evento_id)
SELECT id FROM public.eventos
ON CONFLICT (evento_id) DO NOTHING;
