# Informe Técnico de Auditoría Integral: Ozar Events
**Auditoría Funcional, Técnica, Arquitectónica, de Rendimiento y Experiencia de Usuario (UX)**

- **Sistema Auditado:** Plataforma Ozar Events (Arquitectura Multitenant)
- **Componentes:**
  - Backend: Spring Boot 3.5.10 / Java 21 / Hibernate 6.6 / Flyway 11 / PostgreSQL 17 (Supabase AWS us-west-2)
  - Frontend: Vite 6.4.1 / React 19 / TypeScript 5.8 / Tailwind CSS / Lucide / TanStack Query v5 / ECharts
- **Fecha de Auditoría:** 10 de Octubre de 2026
- **Entorno de Pruebas:** `http://127.0.0.1:5173` (Frontend) y `http://127.0.0.1:8080` (Backend API)
- **Usuario de Evaluación:** `admin@gmail.com` (Rol: `ROLE_ADMIN`)
- **Estado General del Sistema:** **Operativo Condicional** (Requiere resolución de bloqueos P0/P1 antes de puesta en producción abierta).

---

## 1. Resumen Ejecutivo

La plataforma **Ozar Events** presenta un diseño técnico ambicioso, moderno y altamente estructurado. Destaca por una arquitectura multitenant basada en esquemas independientes de PostgreSQL (`public` para metadatos globales y `evt_<slug>` para datos operacionales aislados de cada evento), una interfaz de usuario visualmente elegante y reactiva con estética minimalista, y módulos avanzados de alta sofisticación como el **Form Builder visual**, el **Editor de Plantillas de Correo con asistente en 5 pasos**, el **Lienzo Vectorial de Fotochecks Studio** y el motor de **Reportes Dinámicos agnósticos**.

No obstante, la auditoría integral realizada simulando el ciclo de vida completo de un usuario y organizador de eventos reveló un conjunto de fallas funcionales y discrepancias de latencia que comprometen la estabilidad en entornos de alta demanda:

1. **Riesgo Crítico de Creación de Eventos (P0 / P1):** Existe un desfase temporal severo entre el tiempo de aprovisionamiento DDL de esquemas del backend (Flyway ejecuta 9 migraciones sobre el pooler remoto de Supabase en ~51.94 segundos) y el timeout configurado en el cliente frontend (Axios: 45.00 segundos). Esto produce que **toda creación de nuevo evento falle visualmente con `AxiosError: timeout of 45000ms exceeded`**, dejando al usuario atrapado en el asistente y abortando el guardado automático de las preguntas del formulario, a pesar de que el backend culmina la creación en segundo plano.
2. **Crash Crítico en el Módulo de Check-In (P1):** La consulta del historial y matriz de acreditación (`GET /api/v1/admin/eventos/{id}/historial`) colapsa con **HTTP 500 (`NonUniqueResultException`)** debido a inconsistencias de unicidad en la entidad `AccountPayEntity` en la base de datos para el evento en producción, congelando indefinidamente la interfaz de escaneo sin ofrecer recuperación ni retroalimentación de error.
3. **Inexistencia de Endpoints Operativos Clave (P1):** La interfaz de gestión de participantes incluye la acción de eliminar asistentes (`DELETE /api/v1/participantes/{id}`); sin embargo, el backend en `ParticipantController.java` carece de dicho método mapeado, generando errores HTTP 405/404 al intentar depurar registros.
4. **Vulnerabilidad de Gobernanza en Módulos Deshabilitados (P1):** En `EventModuleCapabilityService.java`, los usuarios con rol `ROLE_ADMIN` cuentan con una exención absoluta (`if (isSuperAdmin()) return true;`), lo que permite que peticiones del backend operen y muten datos de módulos que fueron explícitamente desactivados en la configuración del evento.
5. **Módulos No Implementados (P2):** Los módulos de *Boletos* y *Expositores* son cascarones de desarrollo (`EnConstruccionPage`), y *Expositores* ni siquiera se encuentra expuesto en la barra de navegación lateral.
6. **Defectos de Validación y Experiencia de Usuario (P2 / P3):** El formulario público conversacional permite ingresar correos con sintaxis inválida sin bloquear el avance entre secciones, la tabla de participantes emite alertas por colisión de claves React (`key`), y persisten textos de marca cruzada ("Zendov Eventos") y errores ortográficos ("Bienvenio de nuevo!", "nombr").

A continuación se detalla el análisis técnico exhaustivo, las evidencias recopiladas, las métricas de rendimiento y el plan de remediación estructurado.

---

## 2. Alcance de la Auditoría

### 2.1 Flujos y Módulos Evaluados
- **Autenticación y Seguridad:** Flujo de login (`/login`), validación de credenciales inválidas y válidas, manejo de tokens JWT, persistencia de sesión en cookies/localStorage y respuesta del endpoint `/auth/me`.
- **Asistente de Creación de Eventos (`/admin/eventos/nuevo`):**
  - *Paso 1:* Validación de datos generales (nombre, slug, fechas de vigencia) y conmutación de módulos logísticos.
  - *Paso 2 (Form Builder):* Incorporación de preguntas de diversos tipos (Texto corto, Párrafo, Selección/Desplegable, Escala, Archivo), edición de propiedades, reglas de validación (alfanumérico, rangos) y lógica condicional inter-preguntas (`EQUALS`, `NOT_EQUALS`, `CONTAINS`, `IN`).
  - *Persistencia DDL:* Aprovisionamiento de esquema tenant PostgreSQL (`evt_auditoria_qa_2026`) y ejecución de migraciones Flyway (V1 a V9).
- **Módulos Operativos del Evento (Evento de prueba `Carnavales 20206` - ID `8907a62c-b787-42d1-89ce-49725e8de255`):**
  - *Overview:* Tarjetas KPI, ECharts y consistencia de datos de cabecera.
  - *Participantes / Asistentes:* Renderizado de tabla, paginación, filtros de búsqueda, selección de columnas y acciones por fila.
  - *Formulario Builder:* Entorno de diseño visual, grupos de preguntas, ordenamiento y persistencia en `form_config`.
  - *Boletos & Entradas:* Estado del módulo canvas y disponibilidad de emisión.
  - *Terminal Check-In & Scanner:* Matriz de escaneo, entregables y endpoints de historial.
  - *Cobros & Pagos:* Matriz de tarifas multidivisa (USD, PEN, EUR), vigencias y modales de configuración.
  - *Grupos:* Asignación de participantes, grupos por edad/género y contadores de ocupación.
  - *Hoteles & Hospedaje:* Gestión de complejos hoteleros, habitaciones, ocupación de camas y huéspedes sin asignar.
  - *Mensajes / Correos:* Diseñador de comunicaciones en 5 pasos, inyección de variables dinámicas y disparadores automáticos.
  - *Fotochecks Studio:* Lienzo vectorial para credenciales verticales, marco de seguridad, ranura lanyard, tokens QR y renderizado PDF.
  - *Expositores:* Accesibilidad de ruta y estado de desarrollo.
  - *Reportes & Analítica:* Pestaña de gráficos dinámicos y exportador de listas configurable.
  - *Configuración / Editar:* Edición de metadatos, actualización de slug y toggle de módulos.
- **Formulario Público de Inscripción (`/registro/carnavales-20206`):**
  - Navegación conversacional en 4 secciones.
  - Comportamiento de validadores obligatorios, máscaras numéricas de DNI y formato de correo.

### 2.2 Restricciones Operativas Mantenidas
- Se emplearon datos identificables de prueba (`Auditoría QA 2026`, `Auditor Control Calidad`).
- No se eliminaron ni alteraron eventos preexistentes ni los 10 asistentes registrados en el evento activo.
- No se ejecutaron disparos masivos reales de correo a través del proveedor AWS SES configurado en backend.
- No se procesaron cobros financieros reales contra pasarelas bancarias.
- No se ejecutaron pruebas de estrés destructivas que pudieran degradar la base de datos remota de Supabase.

---

## 3. Resultados de las Pruebas Funcionales

| ID | Área | Funcionalidad | Resultado esperado | Resultado obtenido | Estado | Evidencia |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **TC-01** | Auth | Login con credenciales inválidas | Mostrar error claro 400/401 sin permitir ingreso | Notificación "Usuario no encontrado" (HTTP 400) | **Correcto** | Mensaje de toast y bloqueo en `/login` |
| **TC-02** | Auth | Login con credenciales válidas (`admin@gmail.com`) | Autenticar y redirigir a `/admin` | Redirección inmediata a `/admin` con token válido | **Correcto** | Snapshot de pantalla `/admin` con usuario Fernando |
| **TC-03** | Auth | Consistencia de marca y ortografía en Login | Branding Ozar Events y ortografía impecable | Muestra "Zendov Eventos" y "Bienvenio de nuevo!" | **Fallido** | Textos en DOM de `/login` |
| **TC-04** | Eventos | Validación fechas en creación de evento | Bloquear si `fechaFin < fechaInicio` | Validación frontend impide continuar | **Correcto** | Validación reactiva en `CreateEventStep1` |
| **TC-05** | Eventos | Persistencia temporal en Wizard (Paso 1 -> Paso 2 -> Paso 1) | Mantener datos al pulsar "Volver a datos del evento" | Los campos conservan nombre, fechas y descripción | **Correcto** | Estado en memoria del hook `useCreateEvent` |
| **TC-06** | Eventos | Envío y creación del evento en backend | Guardar evento, crear esquema BD y redirigir al panel | Backend inserta y provisiona Flyway en 51.94s, pero Axios agota timeout a los 45.00s | **Fallido** | `AxiosError: timeout of 45000ms exceeded`, registro guardado pero UI congelada |
| **TC-07** | Form Builder | Adición y parametrización de preguntas | Crear preguntas Texto Corto y Dropdown con opciones | Preguntas creadas, editables con opciones y requerimientos | **Correcto** | Snapshot de storyboard con opciones y switch obligatorio |
| **TC-08** | Form Builder | Reglas de lógica condicional | Ocultar/mostrar preguntas basadas en respuesta padre | Soporta `EQUALS`, `NOT_EQUALS`, `CONTAINS`, `IN` vinculadas a la pregunta superior | **Correcto** | Acordeón condicional activo en inspector lateral |
| **TC-09** | Participantes | Listado y renderizado de asistentes | Cargar 10 asistentes registrados sin errores en consola | Tabla muestra asistentes pero genera errores de `key` duplicada en React | **Parcial** | Consola: `Encountered two children with the same key, 8566cfa5...` |
| **TC-10** | Participantes | Eliminación de participantes | Enviar `DELETE /api/v1/participantes/{id}` y borrar | Frontend invoca endpoint inexistente en el controlador backend | **Fallido** | `ParticipantController.java` no tiene `@DeleteMapping("/{id}")` |
| **TC-11** | Boletos | Acceso al módulo de emisión de boletos | Visualizar diseñador canvas de tickets QR | Muestra pantalla informativa "EN DESARROLLO" | **Parcial** | Componente `<EnConstruccionPage>` en `/boletos` |
| **TC-12** | Check-in | Carga de matriz de escaneo e historial | Renderizar listado de asistentes y entregables escaneados | Error HTTP 500 en `/historial`; UI en spinner infinito | **Fallido** | Hibernate `NonUniqueResultException` en `AccountPayEntity` |
| **TC-13** | Pagos | Gestión de tarifas y precios multidivisa | Mostrar tarifas activas y permitir crear nuevas | Tabla renderiza USD/PEN/EUR y abre modal "Nueva Tarifa" | **Correcto** | Snapshot de matriz de tarifas en `/pagos` |
| **TC-14** | Grupos | Distribución de equipos | Visualizar grupos existentes y capacidad | Renderiza grupo "Junior 1" (0/5) y métricas de asignación | **Correcto** | DOM `/grupos` cargado correctamente |
| **TC-15** | Hoteles | Consulta de hoteles y habitaciones | Visualizar capacidad hotelera sin cascada de consultas | Muestra "Hotel Resort" (13 camas), pero ejecuta consulta N+1 en backend | **Parcial** | `HotelService.listarTodos()` itera cuartos y participantes |
| **TC-16** | Correos | Diseñador de plantillas automatizadas | Configurar plantillas con variables dinámicas | Wizard de 5 pasos funcional, soporta etiquetas `[Nombre]`, etc. | **Correcto** | Plantillas Bienvenida, Transporte y Final operativas |
| **TC-17** | Fotochecks | Diseñador vectorial de credenciales y exportación PDF | Lienzo WYSIWYG, ranura lanyard, QR y botón exportar | Lienzo interactivo fluido, genera PDF mediante openhtmltopdf | **Correcto** | Descarga funcional en `/fotochecks` |
| **TC-18** | Expositores | Módulo de stands y patrocinadores | Accesible desde navegación lateral con CRUD | Ruta muestra "EN DESARROLLO" y no existe en sidebar | **Fallido** | Componente stub, no visible en `AdminSidebar.tsx` |
| **TC-19** | Reportes | Analítica dinámica y exportador de listas | Gráficos dinámicos ECharts y exportación configurable | Gráficos y tabla de participantes operativos | **Correcto** | Visualización en pestañas `/reportes` |
| **TC-20** | Configuración | Modificación de metadatos y módulos | Actualizar nombre, fechas, slug y módulos activos | Actualiza nombre y módulos; omite persistencia de slug en BD | **Parcial** | `EventoService.editarEvento` no actualiza `slug` en la entidad |
| **TC-21** | Registro Pub. | Validación de campos obligatorios en formulario | Bloquear avance si faltan datos obligatorios | Muestra "Este campo es obligatorio" y enfoca el elemento | **Correcto** | Sección 1 y Sección 2 bloquean avance vacío |
| **TC-22** | Registro Pub. | Validación de formato de correo electrónico | Exigir formato RFC (`@` y dominio) antes de avanzar | Permite avanzar con `correo-invalido` a la sección 4 | **Fallido** | Inconsistencia en validador de email del formulario público |
| **TC-23** | Registro Pub. | Validación de Documento de Identidad (DNI) | Exigir exactamente 8 dígitos y bloquear letras | Filtra caracteres alfabéticos y exige 8 números | **Correcto** | Muestra "El DNI debe tener exactamente 8 dígitos." |
| **TC-24** | Seguridad | Control de acceso por módulo inactivo | Bloquear mutaciones en módulos desactivados para el evento | Admins eluden `@RequiresModule` por bypass de superadmin | **Fallido** | `EventModuleCapabilityService.isCurrentTenantModuleEnabled` |

---

## 4. Hallazgos Detallados por Módulo

### 4.1 Autenticación y Sesión
- **Funcionalidades Probadas:** Inicio de sesión con credenciales erróneas y correctas, redirección a `/admin`, interceptor Axios para adjuntar `Authorization: Bearer <token>`, y manejo de sesión caducada.
- **Errores Detectados:** Al montar la vista de login, se disparan 2 solicitudes duplicadas simultáneas a `/auth/me` que devuelven HTTP 401 debido a que no existe aún token en almacenamiento.
- **Inconsistencias de Marca:** La interfaz muestra `"Hello Zendov Eventos!"` y copyright `"Zendov Eventos v1.0"`, lo cual confunde al cliente final que contrata la suite como *Ozar Events*. Asimismo, el encabezado presenta una errata tipográfica: `"Bienvenio de nuevo!"` (falta la letra 'd').
- **Mejora Sugerida:** Desactivar la verificación anticipada de sesión en la ruta `/login` si no hay token persistido, unificar los textos bajo el branding de Ozar Events y corregir la ortografía.

### 4.2 Asistente de Creación de Eventos (`CreateEventWizard`)
- **Funcionalidades Probadas:** Paso 1 (Datos generales y conmutación de 7 módulos logísticos), Paso 2 (Form Builder inicial), navegación hacia adelante y atrás.
- **Error Crítico Detectado (P0):**
  - Al pulsar `"Crear Evento"` en el Paso 2, el frontend envía `POST /api/v1/eventos`.
  - El backend crea el registro en la tabla global `eventos` y de inmediato invoca de manera síncrona:
    ```java
    tenantMigrationService.initDatabaseForTenant(tenantId);
    ```
  - Este servicio corre 9 migraciones Flyway (creando tablas de participantes, preguntas, tarifas, hoteles, grupos, etc.) conectándose al pooler remoto de Supabase en AWS Oregon.
  - La ejecución completa toma **51.94 segundos** (verificado en logs del servidor: inicio 20:44:17, finalización 20:45:09).
  - En el frontend, `axiosInstance.ts` define un timeout estricto:
    ```typescript
    timeout: 45000 // 45 segundos
    ```
  - Exactamente a los 45.00 segundos, la promesa de Axios revienta con `AxiosError: timeout of 45000ms exceeded`, arrojando una alerta roja al usuario y dejándolo varado en la pantalla de edición, **a pesar de que el backend terminó de crear el esquema exitosamente 7 segundos después**.
- **Impacto de Datos:** Como el cliente se cancela por timeout, la llamada subsiguiente para guardar las preguntas del formulario nunca se ejecuta, dejando el nuevo evento creado en base de datos pero sin sus campos de formulario persistidos.
- **Mejora Sugerida:** Ejecutar el aprovisionamiento DDL de Flyway de forma asíncrona mediante un `CompletableFuture` / `@Async` devolviendo HTTP 202 Accepted con polling de estado, o ampliar el timeout del cliente y optimizar las migraciones en un único snapshot consolidado de inicialización.

### 4.3 Formulario Builder Visual
- **Funcionalidades Probadas:** Creación, reordenamiento, edición de etiquetas, placeholders, textos de ayuda, opciones de respuesta, validadores de longitud/regex y lógica condicional inter-preguntas.
- **Inconsistencias Detectadas:** En el grupo predeterminado generado por la plantilla del sistema se visualiza la descripción: `"Informaciòn básica - Ingrese su nombr y apellidos"` (falta la letra 'e' en *nombre* y acento grave en lugar de agudo).
- **Persistencia:** La configuración visual se almacena en la columna `form_config` (tipo `jsonb`) en la tabla `eventos`, mientras que las preguntas operacionales se persisten en la tabla `campos_formulario` del esquema tenant. Esta separación es correcta para desacoplar el storyboard del motor relacional.

### 4.4 Participantes / Asistentes
- **Funcionalidades Probadas:** Renderizado de la cuadrícula de 10 asistentes con estados generales, estados de pago, asignaciones de transporte y buscador reactivo.
- **Errores Detectados:**
  - **Colisión de Keys en React (DOM reconciliation warning):** La consola del navegador registra:
    ```text
    Encountered two children with the same key, 8566cfa5-18db-4258-8918-3fe6532ce314
    Encountered two children with the same key, 0c897960-1883-4f6f-9c4c-2c22a7b3b8bc
    ```
    Ocurre porque en `ParticipantsTable.tsx` se renderizan elementos compuestos (filas principales y subfilas/paneles móviles) utilizando el mismo `participante.id` como key sin prefijo distintivo (`row-${id}`, `detail-${id}`).
  - **Acción Inoperativa de Eliminación (HTTP 405/404):** El frontend tiene implementado el método `adminService.deleteParticipante(id)`, pero en el backend `ParticipantController.java` **no existe ninguna anotación `@DeleteMapping("/{id}")`**. Cualquier intento del administrador por suprimir un asistente falla.

### 4.5 Boletos & Entradas
- **Funcionalidades Probadas:** Acceso a la ruta `/admin/eventos/{id}/boletos`.
- **Estado Actual:** El módulo es un placeholder visual basado en `<EnConstruccionPage>` con el mensaje: *"Módulo Canvas para diseño y emisión de boletos con código QR"*. No cuenta con lógica de emisión ni almacenamiento de tickets en base de datos.

### 4.6 Terminal Check-In & Scanner
- **Funcionalidades Probadas:** Carga de la matriz de escaneos, filtro por nombre/DNI y pestañas de configuración de beneficios y credenciales de staff.
- **Fallo Crítico Backend (HTTP 500):**
  - Al ingresar a la pantalla, se invoca `GET /api/v1/admin/eventos/8907a62c-b787-42d1-89ce-49725e8de255/historial`.
  - El servidor responde con HTTP 500 y la traza:
    ```text
    org.hibernate.NonUniqueResultException: More than one row with the given identifier was found: 
    8566cfa5-18db-4258-8918-3fe6532ce314, for class: com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity
    ```
  - **Causa Raíz:** En la tabla `cuenta_pago` del esquema `evt_carnavales_20206`, existen dos o más registros con el mismo identificador o asociados de forma anómala en la relación `@OneToOne` con `ParticipantsEntity`, violando la expectativa de resultado único de Hibernate al resolver el grafo de objetos.
  - **Defecto UX:** La interfaz frontend carece de captura de error en el hook `useScannerMatriz`; se queda mostrando perpetuamente el texto `"Cargando matriz de escaneos…"` sin ofrecer mensaje de error ni botón de reintento.

### 4.7 Cobros y Pagos
- **Funcionalidades Probadas:** Listado de tarifas activas, montos multidivisa (USD, PEN, EUR), fechas de vigencia y apertura del modal de creación de tarifa.
- **Comportamiento:** Correcto. La tabla responde de manera limpia, sin advertencias en consola ni sobrecargas en red.

### 4.8 Grupos & Delegaciones
- **Funcionalidades Probadas:** Vista de equipos ("Junior 1" 10–30 años, Femenino, 0/5 ocupación), buscador de grupos y botón de asignación masiva.
- **Comportamiento:** Operativo y consistente con la configuración del evento.

### 4.9 Hoteles y Hospedaje
- **Funcionalidades Probadas:** Registro de establecimientos ("Hotel Resort", 13 camas), ocupación y listado de huéspedes pendientes.
- **Hallazgo de Rendimiento (Problema N+1 en Backend):**
  - En `HotelService.java`, el método `listarTodos()` consulta primero todos los hoteles del tenant:
    ```java
    List<HotelEntity> hoteles = hotelRepository.findAll();
    ```
  - Luego mapea cada hotel invocando `hotel.getHabitaciones()`, y por cada habitación llama a `habitacion.getParticipantes().size()` para computar la ocupación.
  - Al no utilizar un `JOIN FETCH` ni proyección DTO optimizada, esto dispara **1 consulta inicial + N consultas de habitaciones + M consultas de participantes** sobre la base de datos remota de Supabase, degradando severamente el tiempo de respuesta si el evento cuenta con decenas de hoteles y cientos de habitaciones.

### 4.10 Correos & Notificaciones Automáticas
- **Funcionalidades Probadas:** Asistente de configuración de 5 pasos para 3 correos automáticos (Bienvenida, Transporte y Acreditación Final), inyección de variables dinámicas (`[Nombre del participante]`) y toggles de activación.
- **Comportamiento:** Módulo maduro y de excelente calidad visual. Respeta los lineamientos editoriales y el almacenamiento de plantillas.

### 4.11 Fotochecks Studio (Acreditaciones)
- **Funcionalidades Probadas:** Editor visual de acreditaciones verticales con ranura para cordón lanyard, silueta de participante, variables dinámicas (`[nombre]`, `[grupo]`, `[hotel]`), código QR y botón de exportación PDF.
- **Comportamiento:** La generación del PDF utiliza virtual threads de Java 21 y la librería `openhtmltopdf-pdfbox` en `FotocheckService.java`, renderizando el documento en memoria con alta fidelidad gráfica.
- **Oportunidad de Mejora:** El diseño del fotocheck no se persiste en la base de datos; el frontend almacena el esquema en memoria y lo envía íntegramente en el cuerpo de la solicitud de exportación (`FotocheckExportRequestDTO`). Si el usuario recarga la página, los cambios en posiciones de elementos se resetean al diseño inicial.

### 4.12 Expositores & Stands
- **Funcionalidades Probadas:** Acceso a `/admin/eventos/{id}/expositores`.
- **Estado Actual:** Muestra la pantalla stub `<EnConstruccionPage>` ("EN DESARROLLO"). No se encuentra enlazado en el componente de menú lateral `AdminSidebar.tsx`.

### 4.13 Reportes & Analítica Dinámica
- **Funcionalidades Probadas:** Dashboard de gráficos dinámicos, desglose modular (Hospedaje, Grupos, Pagos, Transporte) y exportador de listas configurable con filtros multidimensionales.
- **Comportamiento:** Operativo. La consola registra únicamente una advertencia menor de Apache ECharts: `Specified grid.containLabel but no use(LegacyGridContainLabel); use grid.outerBounds instead`.

### 4.14 Configuración y Edición de Eventos (`EditEventPage`)
- **Funcionalidades Probadas:** Edición de nombre, slug, descripción, conmutación de módulos activos y fechas.
- **Inconsistencia de Persistencia Detectada:** El formulario permite modificar el *slug* del evento y ofrece un botón `"Autogenerar desde nombre"`. Sin embargo, en el backend `EventoService.java`:
  ```java
  entidad.setNombre(requestDTO.getNombre());
  entidad.setDescripcion(requestDTO.getDescripcion());
  entidad.setFechaInicio(requestDTO.getFechaInicio());
  entidad.setFechaFin(requestDTO.getFechaFin());
  // ... módulos ...
  // NOTA: entidad.setSlug(...) NO SE INVOCA
  ```
  El campo `slug` es ignorado deliberadamente o por omisión en `editarEvento`, provocando que el usuario crea haber cambiado la URL amigable cuando en la base de datos permanece el slug original.

### 4.15 Formulario Público de Inscripción (`/registro/{slug}`)
- **Funcionalidades Probadas:** Recorrido conversacional por secciones:
  - *Sección 1:* Nombres y Apellidos. Bloquea avance si están vacíos ("Este campo es obligatorio").
  - *Sección 2:* Fecha de Nacimiento (Día/Mes/Año) y Género. Bloquea avance si no se seleccionan.
  - *Sección 3:* País, Teléfono y Correo Electrónico.
    - 🔴 **Fallo de Validación:** El input de correo electrónico aceptó `"correo-invalido"` y permitió pulsar `"Siguiente"` sin verificar la presencia de arroba ni estructura de dominio.
  - *Sección 4:* Documento de Identidad (DNI).
    - **Validación Exitosa:** Al ingresar letras, la máscara de entrada las eliminó en tiempo real. Al ingresar menos de 8 dígitos (`123`), bloqueó el envío y mostró: `"El DNI debe tener exactamente 8 dígitos."`.

---

## 5. Problemas de Rendimiento y Latencia

A continuación se categorizan los problemas de rendimiento detectados, distinguiendo estrictamente entre **Confirmados**, **Probables** y **Recomendaciones Preventivas**:

### 5.1 Backend y Comunicación con el Servidor
1. **[Confirmado] Latencia Crítica en Creación de Eventos / DDL Provisioning:**
   - **Métrica:** 51.94 segundos de tiempo de ejecución para `POST /api/v1/eventos`.
   - **Causa:** `TenantMigrationService.initDatabaseForTenant()` ejecuta Flyway síncronamente contra el pooler transaccional de Supabase en AWS US-West-2. El establecimiento de múltiples conexiones JDBC y la ejecución secuencial de 9 scripts de migración DDL (`V1` a `V9`) sufren la penalización del Round-Trip Time (RTT) de la red pública.
   - **Impacto:** Falla por timeout en clientes con umbral inferior a 52s.
2. **[Confirmado] Bloqueo 500 en Consulta de Historial Check-In:**
   - **Métrica:** HTTP 500 inmediato (230 ms).
   - **Causa:** `NonUniqueResultException` en Hibernate al intentar resolver `@OneToOne` de `AccountPayEntity` con múltiples registros coincidentes.
3. **[Probable] Cascada de Consultas N+1 en Módulo de Hoteles:**
   - **Métrica:** En un evento con 10 hoteles y 50 habitaciones, se estiman entre 60 y 70 queries SQL consecutivas sobre Supabase Pooler.
   - **Causa:** Navegación por getters de relaciones `LAZY` (`getHabitaciones()`, `getParticipantes().size()`) dentro de un bucle en memoria Java.
4. **[Recomendación Preventiva] Gobernanza de Conexiones en Multitenancy:**
   - `TenantRoutingDataSource` resuelve el esquema dinámicamente mediante `SET search_path TO "evt_..."`. En entornos de alta concurrencia concurriendo contra el connection pooler de Supabase en modo Transaction, el uso de variables de sesión como `search_path` puede sufrir desincronización si las conexiones se reutilizan sin resetear el estado (`DISCARD ALL` o schemas explícitos en consultas SQL).

### 5.2 Frontend y Renderizado
1. **[Confirmado] Colisión de Claves React en Lista de Participantes:**
   - **Métrica:** 4 alertas críticas de reconciliación en consola por cada render de la tabla.
   - **Causa:** Asignación idéntica del UUID del asistente como key en elementos hermanos. Penaliza el Virtual DOM Diffing y puede provocar omisión de celdas al filtrar.
2. **[Confirmado] Desfase de Timeout de Red:**
   - **Métrica:** 45,000 ms en Axios vs 52,000 ms necesarios en inicializaciones pesadas.
3. **[Probable] Carga y Renderizado Pesado de Librerías Gráficas (ECharts):**
   - **Métrica:** El bundle de ECharts se importa sin aislamiento de componentes ligeros, generando avisos de deprecación (`grid.containLabel`).
4. **[Recomendación Preventiva] Falta de Caché y Polling en Hooks de Consulta:**
   - Los hooks `useParticipantes` y `useDashboard` se re-ejecutan en cada cambio de tab si no se ajusta adecuadamente el `staleTime` de TanStack Query, generando peticiones redundantes al backend.

### 5.3 Base de Datos
1. **[Confirmado] Inconsistencia de Datos en Tabla `cuenta_pago`:**
   - Duplicidad de claves o claves foráneas huérfanas en el esquema `evt_carnavales_20206`.
2. **[Recomendación Preventiva] Índices Faltantes para Filtrado Dinámico:**
   - En las tablas de respuestas de formulario (`respuestas_dinamicas`), las búsquedas por texto libre y DNI se realizan escaneando texto JSONB. Para eventos con más de 1,000 participantes, es mandatorio crear índices GIN sobre las columnas de respuestas dinámicas:
     ```sql
     CREATE INDEX idx_participantes_respuestas_gin ON evt_xxx.participantes USING gin (respuestas_dinamicas);
     ```

---

## 6. Problemas de Interfaz y Experiencia de Usuario (UX)

| Componente / Pantalla | Defecto UX Identificado | Impacto en el Usuario | Mejora Sugerida |
| :--- | :--- | :--- | :--- |
| `/login` | Errata "Bienvenio de nuevo!" y branding "Zendov Eventos". | Desconfianza y apariencia no profesional. | Corregir texto a "¡Bienvenido de nuevo!" y branding a "Ozar Events". |
| `/admin/eventos/nuevo` | Falta de guardado en `localStorage` del borrador del wizard. | Si el usuario recarga la página accidentalmente en el Paso 2, pierde el formulario configurado. | Implementar persistencia reactiva en `sessionStorage` para recuperar el estado del asistente. |
| `/formulario-builder` | Texto predeterminado: *"Ingrese su nombr y apellidos"*. | Detalle ortográfico visible para los asistentes si el organizador no edita la descripción. | Corregir string predeterminado en `defaultFormConfig`. |
| `/checkin` | Spinner perpetuo *"Cargando matriz de escaneos…"* ante fallo 500. | El operador en puerta no sabe si el sistema se colgó o si no hay conexión; no hay reintento. | Agregar estado de error visual con botón "Reintentar" y notificación amigable. |
| `/registro/{slug}` | Avance permitido con email sintácticamente inválido (`correo-invalido`). | Asistentes pueden registrarse con correos erróneos sin recibir boletos ni confirmaciones. | Incorporar validador Regex estándar de correo en el botón "Siguiente" de la sección de contacto. |
| `/editar` | El campo *Slug* permite edición, pero no persiste en backend. | Falsa sensación de control; el link público no cambia. | Habilitar la actualización del slug en `EventoService` o bloquear el input con un tooltip explicativo. |
| Barra lateral (`AdminSidebar`) | El módulo de *Expositores* no aparece en el menú. | El administrador no puede descubrir ni acceder al módulo a menos que escriba la URL manual. | Incorporar el enlace condicional en el menú lateral una vez que el módulo sea funcional. |

---

## 7. Clasificación de Problemas por Prioridad

### Prioridad P0 (Crítico - Bloqueo de Sistema o Pérdida de Datos)
- **[P0-1] Timeout de Red en Creación de Eventos:** El asistente de nuevos eventos se bloquea sistemáticamente por timeout de 45s de Axios mientras Flyway aprovisiona el esquema en 52s. Impide el flujo de alta guiada y cancela el guardado de preguntas.

### Prioridad P1 (Alto - Funcionalidad Principal Afectada o Crash de Servidor)
- **[P1-1] Crash 500 en Matriz de Check-In:** Inconsistencia en `AccountPayEntity` (`NonUniqueResultException`) que inhabilita por completo el módulo de acreditación en puerta.
- **[P1-2] Inexistencia de Endpoint para Eliminar Participantes:** Botón de borrado en frontend llama a `DELETE /api/v1/participantes/{id}`, pero el endpoint no existe en `ParticipantController.java`.
- **[P1-3] Bypass de Gobernanza Modular para Administradores:** Exención en `EventModuleCapabilityService` anula la validación `@RequiresModule` para usuarios administradores, permitiendo operar módulos que el evento tiene apagados.

### Prioridad P2 (Medio - Funcionalidad Secundaria o Confusión de Interfaz)
- **[P2-1] Módulos No Desarrollados Expuestos como Activos:** Boletos y Expositores renderizan páginas estáticas de "EN DESARROLLO".
- **[P2-2] Omisión de Actualización de Slug en Edición de Eventos:** `EventoService.editarEvento` no actualiza el slug en la base de datos.
- **[P2-3] Latencia N+1 en Listado de Hoteles:** Mapeo de habitaciones y ocupación genera múltiples consultas SQL consecutivas.
- **[P2-4] Validación de Correo Omitida en Formulario Público:** El formulario permite pasar de sección con cadenas no compatibles con formato email.
- **[P2-5] Colisión de Claves React en Tabla de Asistentes:** IDs duplicados generan avisos de reconciliación en consola.

### Prioridad P3 (Bajo - Errores Menores, Tipografía y Optimización)
- **[P3-1] Inconsistencias de Marca y Copywriting:** Typos ("Bienvenio", "nombr") y menciones residuales de "Zendov Eventos".
- **[P3-2] Advertencia de ECharts en Consola:** Uso de propiedad obsoleta `grid.containLabel`.
- **[P3-3] Pérdida de Diseño Vectorial en Fotochecks:** El lienzo no guarda el esquema en base de datos al recargar la página.

---

## 8. Plan de Acción Recomendado

```mermaid
flowchart TD
    subgraph Etapa 1 [Etapa 1: Inmediata / Hotfixes]
        E1_1["Corregir Timeout Axios a 90s y Aprovisionamiento Asíncrono"]
        E1_2["Depurar duplicados en cuenta_pago (Fix 500 Check-in)"]
        E1_3["Implementar @DeleteMapping en ParticipantController"]
    end

    subgraph Etapa 2 [Etapa 2: Corto Plazo / Estabilidad]
        E2_1["Validación Regex de Email en Formulario Público"]
        E2_2["Ajustar claves únicas en filas de React"]
        E2_3["Persistir slug en EventoService.editarEvento"]
        E2_4["Blindar @RequiresModule sin bypass indiscriminado"]
        E2_5["Error Boundary y estado visual de fallo en Check-in"]
    end

    subgraph Etapa 3 [Etapa 3: Mediano Plazo / Escalabilidad]
        E3_1["Optimizar Flyway: Script Baseline consolidado por Tenant"]
        E3_2["Eliminar N+1 en Hoteles con JOIN FETCH o DTOs"]
        E3_3["Desarrollar módulos reales de Boletos y Expositores"]
        E3_4["Persistir template de Fotochecks en tabla dedicada"]
    end

    Etapa 1 --> Etapa 2
    Etapa 2 --> Etapa 3
```

### Etapa 1: Acciones Inmediatas (Hotfixes de Desbloqueo — Plazo: 24-48 horas)
1. **Desbloqueo de Creación de Eventos:**
   - Aumentar temporalmente en `axiosInstance.ts` el timeout para la ruta `/eventos` a `90000` ms (90 segundos).
   - Envolver el guardado del formulario en el wizard para que, aun si la respuesta tarda, espere con un estado de carga claro antes de fallar.
2. **Corrección de la Base de Datos para Check-in:**
   - Ejecutar script SQL de saneamiento en el esquema `evt_carnavales_20206` para resolver registros duplicados en `cuenta_pago` vinculados al participante `8566cfa5-18db-4258-8918-3fe6532ce314`.
   - Agregar restricción `UNIQUE` en la base de datos sobre la columna `participante_id` en `cuenta_pago` para evitar que vuelva a ocurrir.
3. **Mapeo de Eliminación de Participantes:**
   - Agregar en `ParticipantController.java` el endpoint `@DeleteMapping("/{id}")` que delegue a `participantService.eliminarParticipante(id)`.

### Etapa 2: Mejoras a Corto Plazo (Estabilidad y Consistencia — Plazo: 1-2 semanas)
1. **Blindaje de Validadores:**
   - Añadir validación estricta de expresión regular (`/^[^\s@]+@[^\s@]+\.[^\s@]+$/`) en el campo de correo electrónico del formulario conversacional antes de permitir avanzar a la siguiente sección.
2. **Corrección de Claves React y Componentes UI:**
   - En `ParticipantsTable.tsx`, diferenciar las keys de fila: `key={`row-${p.id}`}` y `key={`expanded-${p.id}`}`.
   - En `CheckInPage.tsx`, añadir un bloque `isError` que muestre una alerta limpia con botón "Reintentar" según los lineamientos de `.agents/AGENTS.md`.
3. **Corrección de Edición de Eventos:**
   - En `EventoService.editarEvento()`, incluir la actualización del slug si es que no colisiona con otro evento existente:
     ```java
     if (requestDTO.getSlug() != null && !requestDTO.getSlug().equals(entidad.getSlug())) {
         // validar unicidad y actualizar
         entidad.setSlug(requestDTO.getSlug());
     }
     ```
4. **Gobernanza Modular Estricta:**
   - En `EventModuleCapabilityService.java`, eliminar la exención automática de superadmin para módulos que pertenecen a la lógica de negocio de un evento particular (si el evento no requiere hoteles, ningún admin debería registrar habitaciones en ese evento a menos que primero active el módulo en configuración).
5. **Corrección de Branding y Copywriting:**
   - Reemplazar "Zendov Eventos" por "Ozar Events", corregir "Bienvenio" y la errata "nombr".

### Etapa 3: Optimizaciones a Mediano Plazo (Rendimiento y Escalabilidad — Plazo: 3-4 semanas)
1. **Optimización de Aprovisionamiento Flyway:**
   - En lugar de ejecutar 9 scripts Flyway secuenciales por conexión remota para cada nuevo evento, generar una migración base consolidada (`V1__baseline_tenant.sql`) que cree todas las tablas en una sola transacción DDL, reduciendo el aprovisionamiento de 52s a menos de 4s.
2. **Optimización SQL en Hoteles y Reportes:**
   - Reescribir `HotelService.listarTodos()` utilizando Spring Data JPA `@Query` con `JOIN FETCH h.habitaciones hab LEFT JOIN FETCH hab.participantes` o una proyección nativa agregada (`COUNT(p.id)`), reduciendo las consultas N+1 a una sola consulta eficiente.
3. **Finalización de Módulos Pendientes:**
   - Implementar el motor de Boletos con generación de tickets PDF/Wallet y la gestión de stands de Expositores, o bien ocultar ambos módulos de la configuración hasta que estén listos para producción.
4. **Persistencia de Fotochecks Studio:**
   - Crear la entidad y tabla `plantilla_fotocheck` en el esquema tenant para que las posiciones, tipografías y reglas de acreditación se guarden en base de datos.

---

## 9. Conclusiones

La plataforma **Ozar Events** posee una base técnica sólida, moderna y de alta calidad visual. Su arquitectura multitenant garantiza un aislamiento robusto de datos entre eventos y clientes, y sus herramientas clave como el Form Builder, Fotochecks Studio y el motor de Notificaciones por Correo demuestran una ingeniería avanzada.

Sin embargo, **el sistema no se encuentra en condiciones de ser desplegado a producción masiva en su estado actual** debido a dos bloqueos principales: el fallo por timeout en la creación de nuevos eventos (P0) y el colapso del historial de check-in (P1).

Ambos problemas tienen causas técnicas identificadas con precisión y soluciones directas que no requieren reestructurar la arquitectura general. Una vez ejecutadas las acciones inmediatas de la Etapa 1 y los blindajes de validación de la Etapa 2, Ozar Events alcanzará el estándar de estabilidad, rendimiento y confiabilidad requerido para operar eventos de gran escala de manera impecable.

---
*Fin del Informe Técnico de Auditoría.*
