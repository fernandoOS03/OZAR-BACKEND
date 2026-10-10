-- V24__create_event_configurations_table.sql
-- Tabla para persistir la configuración modular dinámica de cada evento (Supabase / PostgreSQL)

CREATE TABLE IF NOT EXISTS public.event_configurations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evento_id UUID NOT NULL UNIQUE REFERENCES public.eventos(id) ON DELETE CASCADE,
    pagos_activo BOOLEAN NOT NULL DEFAULT FALSE,
    hoteles_activo BOOLEAN NOT NULL DEFAULT FALSE,
    grupos_activo BOOLEAN NOT NULL DEFAULT FALSE,
    fotochecks_activo BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_event_configurations_evento_id 
    ON public.event_configurations(evento_id);

-- Inicializar configuraciones para eventos existentes a partir de las columnas actuales
INSERT INTO public.event_configurations (evento_id, pagos_activo, hoteles_activo, grupos_activo, fotochecks_activo)
SELECT 
    id, 
    requiere_pagos, 
    requiere_hoteles, 
    requiere_grupos, 
    requiere_fotochecks
FROM public.eventos
ON CONFLICT (evento_id) DO NOTHING;
