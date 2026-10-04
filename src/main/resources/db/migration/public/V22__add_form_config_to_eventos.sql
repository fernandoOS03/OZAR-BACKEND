-- ============================================================
-- V22__add_form_config_to_eventos.sql
-- Persistencia de la configuración visual del formulario de registro.
--
-- Hasta ahora esta configuración vivía solo en el `localStorage` del navegador
-- del administrador. La tabla `campos_formulario` sí es la fuente de verdad de las
-- PREGUNTAS, pero `navigationMode`, el tema, el comportamiento y las pantallas
-- de bienvenida/éxito no tenían dónde guardarse: se perdían en cuanto el
-- administrador cerraba el navegador y nunca llegaban al participante.
--
-- Esta columna guarda SOLO lo visual. Las preguntas NO se duplican aquí: siguen
-- en `campos_formulario` (schema del tenant) y se leen de ahí. Quien mezcle
-- preguntas dentro de este JSON reintroduce la duplicación y las dos copias
-- pueden divergir.
-- ============================================================

ALTER TABLE eventos
    ADD COLUMN IF NOT EXISTS form_config JSONB;

-- Sin valor por defecto: un evento sin configurar debe distinguishable de uno
-- configurado con el schema vacío. `NULL` = nunca se guardó.