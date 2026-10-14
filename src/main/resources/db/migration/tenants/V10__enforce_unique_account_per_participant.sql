-- La relación JPA es uno-a-uno; la base debe imponer la misma cardinalidad.
-- Si este bloque falla, primero se debe sanear cuenta_pago en el tenant.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM cuenta_pago
        WHERE participante_id IS NOT NULL
        GROUP BY participante_id
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION
            'No se puede aplicar uq_cuenta_pago_participante: existen cuentas duplicadas por participante';
    END IF;
END
$$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_cuenta_pago_participante
    ON cuenta_pago(participante_id)
    WHERE participante_id IS NOT NULL;
