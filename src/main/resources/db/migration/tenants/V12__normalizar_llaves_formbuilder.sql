-- ==========================================================
-- V12: Normalizar llaves prefijadas del FormBuilder
-- Los campos creados con el FormBuilder de la administración
-- guardan llaves como 'key_1786033324323_0_nombres'. El backend
-- espera llaves canónicas (nombres, apellidos, email, ...).
-- Esta migración renombra las llaves de campos_formulario, de las
-- respuestas de participantes y de los criterios dinámicos de
-- grupos a su sufijo canónico (la parte posterior al último '_').
-- ==========================================================

DO $$
DECLARE
    fila RECORD;
    llaveNueva TEXT;
BEGIN
    FOR fila IN
        SELECT id, llave
        FROM campos_formulario
        WHERE llave LIKE 'key\_%'
    LOOP
        llaveNueva := substring(fila.llave FROM '[^_]+$');

        -- Saltar si el sufijo no es utilizable o ya existe otro campo con esa llave
        IF llaveNueva IS NULL OR llaveNueva = '' OR llaveNueva = fila.llave
           OR EXISTS (SELECT 1 FROM campos_formulario c WHERE c.llave = llaveNueva AND c.id <> fila.id) THEN
            CONTINUE;
        END IF;

        -- 1. Renombrar la llave del campo
        UPDATE campos_formulario SET llave = llaveNueva WHERE id = fila.id;

        -- 2. Renombrar la llave en las respuestas de los participantes
        UPDATE participantes
        SET respuestas_dinamicas = (respuestas_dinamicas - fila.llave)
                                  || jsonb_build_object(llaveNueva, respuestas_dinamicas -> fila.llave)
        WHERE respuestas_dinamicas IS NOT NULL
          AND respuestas_dinamicas ? fila.llave
          AND NOT EXISTS (
              SELECT 1 FROM participantes p2
              WHERE p2.id = participantes.id
                AND p2.respuestas_dinamicas ? llaveNueva
                AND p2.respuestas_dinamicas -> llaveNueva IS DISTINCT FROM participantes.respuestas_dinamicas -> fila.llave
          );

        -- 3. Renombrar la llave en los criterios dinámicos de los grupos
        UPDATE grupos
        SET criterios_dinamicos = (criterios_dinamicos - fila.llave)
                                  || jsonb_build_object(llaveNueva, criterios_dinamicos -> fila.llave)
        WHERE criterios_dinamicos IS NOT NULL
          AND criterios_dinamicos ? fila.llave
          AND NOT EXISTS (
              SELECT 1 FROM grupos g2
              WHERE g2.id = grupos.id
                AND g2.criterios_dinamicos ? llaveNueva
                AND g2.criterios_dinamicos -> llaveNueva IS DISTINCT FROM grupos.criterios_dinamicos -> fila.llave
          );
    END LOOP;
END $$;