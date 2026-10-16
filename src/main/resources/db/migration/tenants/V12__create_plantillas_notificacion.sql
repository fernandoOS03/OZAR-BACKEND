DO $$
BEGIN
    IF EXISTS (SELECT FROM information_schema.tables WHERE table_name = 'plantillas_correo') THEN
        ALTER TABLE plantillas_correo RENAME TO plantillas_notificacion;
    END IF;
END $$;

ALTER TABLE plantillas_notificacion 
    ADD COLUMN IF NOT EXISTS canal_notificacion VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
    ADD COLUMN IF NOT EXISTS adjuntar_boleto BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS incluir_enlace_boleto BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE plantillas_notificacion 
    DROP CONSTRAINT IF EXISTS plantillas_correo_tipo_disparador_key;
ALTER TABLE plantillas_notificacion 
    DROP CONSTRAINT IF EXISTS uk_plantilla_disparador_canal;
ALTER TABLE plantillas_notificacion 
    ADD CONSTRAINT uk_plantilla_disparador_canal UNIQUE (tipo_disparador, canal_notificacion);
