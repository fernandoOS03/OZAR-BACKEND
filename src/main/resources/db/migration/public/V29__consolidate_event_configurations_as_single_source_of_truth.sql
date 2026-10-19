-- V29__consolidate_event_configurations_as_single_source_of_truth.sql
-- Consolida public.event_configurations como la única fuente de verdad para los módulos activos.
-- Agrega boletos_activo y notificaciones_activo, migra datos desde public.eventos y elimina las columnas duplicadas.

-- 1. Agregar columnas boletos_activo y notificaciones_activo a public.event_configurations
ALTER TABLE public.event_configurations
ADD COLUMN IF NOT EXISTS boletos_activo BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE public.event_configurations
ADD COLUMN IF NOT EXISTS notificaciones_activo BOOLEAN NOT NULL DEFAULT FALSE;

-- 2. Asegurar que todos los eventos existentes tengan registro en public.event_configurations con los valores actuales de public.eventos
INSERT INTO public.event_configurations (
    evento_id,
    pagos_activo,
    viajes_activo,
    hoteles_activo,
    grupos_activo,
    fotochecks_activo,
    boletos_activo,
    notificaciones_activo
)
SELECT 
    id,
    requiere_pagos,
    requiere_viajes,
    requiere_hoteles,
    requiere_grupos,
    requiere_fotochecks,
    requiere_boletos,
    requiere_notificaciones
FROM public.eventos
ON CONFLICT (evento_id) DO UPDATE SET
    pagos_activo = EXCLUDED.pagos_activo,
    viajes_activo = EXCLUDED.viajes_activo,
    hoteles_activo = EXCLUDED.hoteles_activo,
    grupos_activo = EXCLUDED.grupos_activo,
    fotochecks_activo = EXCLUDED.fotochecks_activo,
    boletos_activo = EXCLUDED.boletos_activo,
    notificaciones_activo = EXCLUDED.notificaciones_activo,
    updated_at = now();

-- 3. Eliminar columnas duplicadas de public.eventos
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_pagos;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_viajes;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_hoteles;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_grupos;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_boletos;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_notificaciones;
ALTER TABLE public.eventos DROP COLUMN IF EXISTS requiere_fotochecks;
