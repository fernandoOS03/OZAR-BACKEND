ALTER TABLE public.event_configurations
    ADD COLUMN IF NOT EXISTS fotocheck_config JSONB;

ALTER TABLE public.event_configurations
    DROP CONSTRAINT IF EXISTS event_configurations_fotocheck_config_object_chk;

ALTER TABLE public.event_configurations
    ADD CONSTRAINT event_configurations_fotocheck_config_object_chk
    CHECK (fotocheck_config IS NULL OR jsonb_typeof(fotocheck_config) = 'object');
