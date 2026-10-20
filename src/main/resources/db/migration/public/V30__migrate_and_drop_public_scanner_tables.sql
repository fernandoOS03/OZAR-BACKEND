-- ============================================================
-- V30__migrate_and_drop_public_scanner_tables.sql
-- Backfill de beneficios y escaneos de public hacia cada esquema evt_*
-- y posterior eliminación de las tablas de public (staff se mantiene).
-- ============================================================

DO $$
DECLARE
    r RECORD;
    target_schema TEXT;
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' AND table_name = 'beneficios') THEN
        FOR r IN SELECT id, tenant_id FROM public.eventos WHERE tenant_id IS NOT NULL AND tenant_id != 'public' LOOP
            target_schema := r.tenant_id;
            
            -- Verificar si el schema del tenant existe en la base de datos
            IF EXISTS (SELECT 1 FROM information_schema.schemata WHERE schema_name = target_schema) THEN
                -- Crear tablas en el tenant si aún no han ejecutado V14
                EXECUTE format('
                    CREATE TABLE IF NOT EXISTS %I.beneficios (
                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                        nombre VARCHAR(150) NOT NULL,
                        orden INT NOT NULL DEFAULT 0,
                        estado BOOLEAN NOT NULL DEFAULT true,
                        created_at TIMESTAMP NOT NULL DEFAULT NOW()
                    );
                    CREATE TABLE IF NOT EXISTS %I.escaneos (
                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                        participante_id UUID NOT NULL REFERENCES %I.participantes(id) ON DELETE CASCADE,
                        beneficio_id UUID NOT NULL REFERENCES %I.beneficios(id) ON DELETE CASCADE,
                        staff_id UUID REFERENCES public.staff(id),
                        fecha_escaneo TIMESTAMP NOT NULL DEFAULT NOW(),
                        estado BOOLEAN NOT NULL DEFAULT true,
                        CONSTRAINT uq_escaneo_participante_beneficio UNIQUE (participante_id, beneficio_id)
                    );
                ', target_schema, target_schema, target_schema, target_schema);

                -- Traspasar beneficios del evento hacia el tenant
                EXECUTE format('
                    INSERT INTO %I.beneficios (id, nombre, orden, estado)
                    SELECT b.id, b.nombre, b.orden, b.estado
                    FROM public.beneficios b
                    WHERE b.evento_id = %L
                    ON CONFLICT (id) DO NOTHING;
                ', target_schema, r.id);

                -- Traspasar escaneos si la tabla public.escaneos existe
                IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' AND table_name = 'escaneos') THEN
                    EXECUTE format('
                        INSERT INTO %I.escaneos (id, participante_id, beneficio_id, staff_id, fecha_escaneo, estado)
                        SELECT e.id, e.participante_id, e.beneficio_id, e.staff_id, e.fecha_escaneo, e.estado
                        FROM public.escaneos e
                        WHERE e.beneficio_id IN (SELECT id FROM %I.beneficios)
                        ON CONFLICT (participante_id, beneficio_id) DO NOTHING;
                    ', target_schema, target_schema);
                END IF;
            END IF;
        END LOOP;
    END IF;
END $$;

-- Eliminar tablas obsoletas del esquema public (staff permanece intacto)
DROP TABLE IF EXISTS public.escaneos CASCADE;
DROP TABLE IF EXISTS public.beneficios CASCADE;
