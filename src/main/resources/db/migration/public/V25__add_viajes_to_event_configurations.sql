-- V25__add_viajes_to_event_configurations.sql
-- Agregar columna viajes_activo a event_configurations y sincronizar eventos existentes

ALTER TABLE public.event_configurations
ADD COLUMN IF NOT EXISTS viajes_activo BOOLEAN NOT NULL DEFAULT FALSE;

-- Sincronizar valor existente desde eventos
UPDATE public.event_configurations ec
SET viajes_activo = e.requiere_viajes
FROM public.eventos e
WHERE ec.evento_id = e.id;
