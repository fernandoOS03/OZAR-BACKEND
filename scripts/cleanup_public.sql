-- cleanup_public.sql
-- Ejecutar en la base de datos db_zendovevents para eliminar tablas
-- de tenant que fueron creadas erróneamente en el esquema public.

-- Eliminar en orden inverso de dependencias (CASCADE se encadena)
DROP TABLE IF EXISTS public.escaneos CASCADE;
DROP TABLE IF EXISTS public.plantillas_correo CASCADE;
DROP TABLE IF EXISTS public.habitaciones CASCADE;
DROP TABLE IF EXISTS public.hoteles CASCADE;
DROP TABLE IF EXISTS public.configuracion_tarifa CASCADE;
DROP TABLE IF EXISTS public.transacciones CASCADE;
DROP TABLE IF EXISTS public.cuenta_pago CASCADE;
DROP TABLE IF EXISTS public.informacion_viaje CASCADE;
DROP TABLE IF EXISTS public.campos_formulario CASCADE;
DROP TABLE IF EXISTS public.grupos CASCADE;
DROP TABLE IF EXISTS public.participantes CASCADE;
