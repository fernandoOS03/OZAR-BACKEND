# 📋 Reporte de Auditoría Técnica (re-auditoría)

> **Proyecto:** `zendov-backend` (OZAR-BACKEND) · **Fecha:** 2026-11-22 · **Rama:** `develop` (HEAD `722c06b`; auditoría previa sobre `115d022`)
> **Método:** relectura del código de cada hallazgo anterior, revisión del diff completo (311 archivos, 330 archivos Java en `src/main`) y lectura del módulo nuevo de fotochecks (`Badge*`).
> **Verificación ejecutada:** `./mvnw test-compile` → BUILD SUCCESS; `./mvnw test` → **620 tests, 0 fallos, 0 omitidos**.
> **Límite del alcance:** el acceso a `.env` fue bloqueado durante esta sesión, así que **no pude comprobar** si la clave JWT y las credenciales fueron rotadas (ver C-04). Los hallazgos marcados "verificar" son deducciones estáticas.
> **Secretos:** este reporte no reproduce valores de credenciales.
> **Actualización posterior (2026-11-22):** se aplicaron correcciones a N-01, P-01, P-02, P-03 y a la parte de workflow de P-08. Tras ellas, `./mvnw test` → **636 tests, 0 fallos, 0 omitidos** (16 tests nuevos). Siguen sin probarse contra PostgreSQL real. Ver "Correcciones aplicadas" en la sección 1.

---

## 1. Resumen Ejecutivo

### Estado general
- **De los 40 hallazgos anteriores:** 20 resueltos, 14 parciales y 6 pendientes (detalle en la tabla de abajo).
- **Los fixes más importantes están bien hechos:** borrado en R2 limitado al prefijo del dueño y sin `logoUrl` editable, lista cerrada método+ruta en `TenantFilter`, rate limit en tres dimensiones para el código de viaje, `JwtUtil` que exige Base64 ≥256 bits, guard en `TenantRunner`, sanitizador OWASP, `ResponseEntityExceptionHandler`, índice único de operación, advisory locks en asignaciones masivas, regex con tiempo máximo, CI con tests, imagen sin root.
- **Hay una regresión importante:** el guard anti-transacción-anidada de `TenantRunner` hace fallar `EventoService.editarEvento` cada vez que se cambia un módulo (N-01).
- **Módulo nuevo (`Badge*`):** el renderizado pasó de HTML a dibujo directo con OpenPDF (elimina la superficie de inyección HTML/CSS). A cambio introduce exportación asíncrona, PDFs con datos personales en R2 sin caducidad y carga de todos los participantes en memoria (P-09).
- **Pruebas:** las 620 pruebas usan mocks; ninguna corre contra PostgreSQL real. Los fixes de `search_path`, índices parciales, advisory locks y consultas `jsonb` no están cubiertos (P-14).

### Estado de los hallazgos anteriores

| ID | Estado | Nota |
|----|:------:|------|
| C-01 Borrado arbitrario en R2 | ✅ | `logoUrl` fuera del DTO; `eliminarArchivoPorUrl` valida prefijo y `..`; borrado `afterCommit`. Residual en P-12. |
| C-02 Lectura cross-tenant de viajes | ✅ | Lista cerrada + `assertCurrentUserOwnsTenant` en el servicio. |
| C-03 Código de viaje débil | ✅ | 10 caracteres (~50 bits), límites por IP/documento/tenant, `boletoUrl` validado. Residual en P-06. |
| C-04 Secreto JWT / `.env` en OneDrive | ⚠️ | Código endurecido; rotación y ubicación **no verificables**. |
| C-05 Pool agotado por transacciones anidadas | ⚠️ | Orquestadores sin `@Transactional` y guard en runtime. Introduce N-01; métricas no activas (P-08). *N-01 corregido en código después de la revisión; las métricas siguen pendientes.* |
| M-01 Caché de tenants | ✅ | Sin evicción por request, negativos cacheados, SQL por tipo de identificador. |
| M-02 `search_path` en release | ⚠️ | Se ejecuta el `SET`, pero probablemente se revierte (P-02). *Corregido en código después de la revisión; falta prueba con PostgreSQL real.* |
| M-03 Correo dentro de transacción | ⚠️ | Executor acotado, manejo de errores y envío fuera de la tx; aparece P-01. |
| M-04 Sanitizador HTML | ✅ | OWASP + CSP en preview. |
| M-05 `Exception.class` → 500 | ✅ | Extiende `ResponseEntityExceptionHandler`. |
| M-06 Pagos | ⚠️ | Índice único y CSV resueltos; bloqueos sin usar (P-04). |
| M-07 CSV injection | ✅ | |
| M-08 Asignación masiva | ✅ | Advisory lock + `max/min`. |
| M-09 Validación dinámica | ✅ | `TimeBoundedCharSequence`, límites, `equals` exacto, cast seguro. |
| M-10 PIN de staff | ✅ | 8 dígitos, 3 cubos de rate limit. |
| M-11 Atribución de staff | ✅ | Usa `CustomUserDetails.getUserId()`. |
| M-12 `SecurityConfig` | ✅ | Rutas alineadas, PATCH por `{id}`, migraciones ya no `permitAll`. |
| M-13 Proxies | ✅ | CIDR soportado + `forward-headers-strategy=native`. |
| M-14 Migraciones | ✅ | Sin `repair()`, `out-of-order=false` por defecto, `pg_advisory_lock`. |
| M-15 Alta de evento | ❌ | Sin cambios (P-05). |
| M-16 Sesión JWT | ✅ | `token_version`, denylist solo positiva, jjwt 0.12.6. Residual P-03, P-07. |
| M-17 Listados | ⚠️ | Eventos filtrados en SQL; participantes y viajes aún permiten lista completa (P-10). |
| M-18 `ReportesService` | ✅ | Caché unificada, errores propagados, campo `parcial`. |
| M-19 Fotochecks | ✅ | Reemplazado por módulo `Badge*`; riesgos nuevos en P-09. |
| M-20 URLs de assets | ⚠️ | Validador obligatorio y aplicado; quedan constructores fail-open y host Cloudinary (P-11). |
| M-21 CI/contenedor | ⚠️ | Tests en CI, usuario no root, Swagger off, `JAVA_OPTS`; falta P-08. |
| M-22 CORS | ⚠️ | `*` rechazado en Security, pero hay una segunda configuración (P-13). |
| M-23 Código moldeado por tests | ❌ | Persiste (P-11). |
| M-24 Clases grandes | ⚠️ | Se extrajeron `FormularioRespuestasValidator`, `DashboardAssembler`, `EventoParticipantesSyncService`; `BadgePdfRendererService` (715), `PayService` (628), `AlmacenamientoService` (622) siguen grandes. |
| M-25 Uploads | ⚠️ | Rate limit, cuota y orden correcto; ver P-12. |
| B-01 JWT inválido en rutas públicas | ✅ | |
| B-02 Login | ❌ | Se reintrodujo enumeración de usuarios (P-03). *Corregido en código después de la revisión.* |
| B-03 DTOs sin límites | ⚠️ | `UserUpdateRequest`/`Login` OK; faltan viaje y evento (B-01 abajo). |
| B-04 `toUpperCase()` | ✅ | |
| B-05 `application.properties.example` | ✅ | Eliminado. |
| B-06 Dependencias | ⚠️ | jjwt actualizado y `ses` sin versión fija; BOM AWS sigue en 2.25.6 y `argLine` igual (B-05 abajo). |
| B-07 `tenantId` público | ❌ | |
| B-08 Boletos | ❌ | |
| B-09 Mensajes internos | ❌ | |
| B-10 `sort` y config | ⚠️ | `PropertyReferenceException` → 400; sin lista blanca ni compresión. |

### Incidencias pendientes por severidad

| Severidad | Al revisar | Hoy (abiertos) |
|-----------|-----------:|---------------:|
| 🔴 Crítica | 2 | 1 (C-04) |
| 🟠 Media   | 14 | 11 |
| 🟡 Baja    | 6 | 6 |
| **Total**  | **22** | **18** |

"Hoy" descuenta N-01, P-01, P-02 y P-03, corregidos en código. P-08 sigue contado como abierto (falta Actuator). Los cuatro corregidos aún no se validaron contra PostgreSQL real.

### Correcciones aplicadas tras esta revisión

| ID | Estado | Archivos de producción | Falta |
|----|:------:|------------------------|-------|
| N-01 | ✅ en código | `EventoService` | Prueba con PostgreSQL real; decidir el manejo de fallo del recálculo post-commit |
| P-01 | ✅ en código | `ParticipantRepository` | Envío real de prueba; solución estructural opcional (record de variables) |
| P-02 | ✅ en código | `SchemaMultiTenantConnectionProvider` | Prueba con PostgreSQL real |
| P-03 | ✅ en código | `AuthService` | Eliminar `UserNotRegisteredException` si no se usa; revisar `trusted-proxies` |
| P-08 | ⚠️ parcial | `.github/workflows/deploy.yml` | Actuator, `/actuator/**` protegido, protección de rama en GitHub |
| C-04 | ⏳ sin cambios | (operativo) | Rotar secretos y sacar el repo de OneDrive |

---

## 2. Hallazgos Detallados

### [SEVERIDAD: Crítica] - `editarEvento` falla cuando cambia un módulo: el guard de `TenantRunner` se activa dentro de su propia transacción (N-01)
- **Estado (2026-11-22):** ✅ **Corregido en código.** `editarEvento` ya no es `@Transactional`: una transacción corta (`TransactionTemplate`) persiste los cambios y el recálculo de participantes y las métricas corren después del commit. El guard de `TenantRunner` no se modificó. Tests nuevos en `EventoEditarModulosTransaccionTest`. **Falta:** prueba con PostgreSQL real (P-14) y decidir qué hacer si el recálculo falla tras el commit (hoy la edición queda guardada y el cliente recibe 500).
- **Ubicación:** `modulos/eventos/services/EventoService.java:167-218` (`@Transactional editarEvento`), `modulos/eventos/services/EventoParticipantesSyncService.java:~50` (`tenantRunner.runInTenantContext`), `core/multitenancy/TenantRunner.java:~30-40` (guard), `EventoService.java:299` (`completarMetricas`)
- **Diagnóstico:** `PUT /api/v1/eventos/{id}` se ejecuta con `TenantContext = public` (la ruta es global en `TenantFilter`) dentro de una transacción de `editarEvento`. Si cambia cualquier flag de módulo, llama a `eventoParticipantesSyncService.recalcularEstadosParticipantes`, que invoca `tenantRunner.runInTenantContext(evt_x, ...)`. El guard nuevo detecta `cambiandoDeEsquema && transaccionActiva` y lanza `IllegalStateException`. No hay `try/catch`, así que la edición completa se revierte con HTTP 500. Es la operación que habilita/deshabilita pagos, viajes, hoteles, grupos o fotochecks. Además, `mapToDTO(actualizado)` al final llama a `completarMetricas` → `reportesService.obtenerResumen` → `TenantRunner` otra vez, con el mismo guard; ahí la excepción se traga en un `catch` y la respuesta muestra "0 inscritos / $0.00" sin aviso. Ningún test cubre `editarEvento` con cambio de módulos (la búsqueda de `editarEvento`/`recalcularEstadosParticipantes` en `src/test` no devuelve resultados), por eso la suite pasa. Verificar con una llamada real o un test de integración.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  @Transactional
  public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO requestDTO) {
      ...
      EventoEntity actualizado = eventoRepository.save(entidad);
      applicationEventPublisher.publishEvent(new EventoActualizadoEvent(id, actualizado.getTenantId()));
      if (huboCambios && eventoParticipantesSyncService != null) {
          eventoParticipantesSyncService.recalcularEstadosParticipantes(actualizado, ...);   // tenantRunner con tx activa
      }
      return mapToDTO(actualizado);                                                           // métricas con tx activa
  }
  ```
  ```java
  // Después: la tx solo persiste; el recálculo y las métricas corren después del commit
  public EventoResponseDTO editarEvento(UUID id, EventoRequestDTO dto) {
      CambiosModulos cambios = transactionTemplate.execute(s -> aplicarCambios(id, dto));   // tx corta en 'public'
      if (cambios.huboCambios()) {
          eventoParticipantesSyncService.recalcularEstadosParticipantes(cambios.evento(), cambios.anteriores());
      }
      return mapToDTO(cambios.evento());
  }
  // Alternativa: @TransactionalEventListener(AFTER_COMMIT) + @Async("...") para el recálculo masivo.
  ```
  Añadir un test (`@SpringBootTest` con PostgreSQL real o `TransactionSynchronizationManager` simulado) que edite un evento cambiando `requierePagos` y espere 200.
- **Beneficio Técnico:** devuelve la funcionalidad de editar módulos y mantiene el guard de C-05 sin excepciones. El recálculo masivo sale de la transacción de la petición, que además era costoso.

### [SEVERIDAD: Crítica] - Rotación del secreto JWT y de las credenciales: no verificable, y el repositorio sigue en OneDrive (C-04)
- **Ubicación:** `core/security/jwt/JwtUtil.java` (corregido), `.env` (no inspeccionado), ruta `C:\Users\johan\OneDrive\...`
- **Diagnóstico:** el código ahora exige un secreto Base64 de al menos 256 bits y falla al arrancar si no cumple (correcto). Eso implica que el valor anterior (frase legible) ya no arranca, pero no puedo confirmar qué contiene hoy `.env` ni qué usa producción. Si producción conservó la clave anterior con otra codificación, o si las credenciales de BD, R2 y AWS no se rotaron, el riesgo original sigue abierto. La carpeta continúa dentro de OneDrive.
- **Código Actual vs. Corrección:**
  ```java
  // Antes (auditoría 1): Keys.hmacShaKeyFor(CLAVE_SECRETA.getBytes(UTF_8));
  // Ahora: Base64.getDecoder().decode(secretBase64) y raw.length >= 32   // correcto
  ```
  ```text
  Acciones operativas pendientes (no son de código):
  1. openssl rand -base64 48  → nuevo JWT_SECRET_KEY en el gestor de secretos del despliegue (Portainer/GitHub Secrets).
  2. Rotar SPRING_DATASOURCE_PASSWORD, CLOUDFLARE_R2_SECRET_KEY y AWS_SECRET_ACCESS_KEY si el .env estuvo sincronizado.
  3. Mover el repo fuera de OneDrive o excluir .env de la sincronización.
  ```
- **Beneficio Técnico:** cierra el único riesgo crítico que el código no puede resolver por sí solo.

### [SEVERIDAD: Media] - Correos con datos del hotel: `LazyInitializationException` tras mover el envío fuera de la transacción (P-01)
- **Estado (2026-11-22):** ✅ **Corregido en código.** Se añadió `habitacion.hotel` al `@EntityGraph` de `ParticipantRepository.findById`. `grupo.maestro` no se incluyó porque ningún punto del flujo de envío lo lee. Test de contrato en `ParticipantRepositoryFindByIdGraphTest`. **Falta:** confirmar con un envío real y revisar el log de producción por `LazyInitializationException`. La solución estructural (pasar un record con las variables en lugar de la entidad) sigue sin hacerse.
- **Ubicación:** `modulos/notificaciones/services/NotificacionDispatcherService.java:292-296`, `modulos/notificaciones/listeners/NotificacionEventListener.java:79-130`, `modulos/participantes/repositories/ParticipantRepository.java` (`@EntityGraph` de `findById`), `modulos/hoteles/entities/HabitacionEntity.java:76-78`
- **Diagnóstico:** el listener lee el participante dentro de `runInTenantContext` y envía **después**, con la entidad ya desasociada de la sesión (cambio correcto para no retener la conexión). `construirVariables` accede a `participante.getHabitacion().getHotel().getNombre()`. `findById` carga por grafo `travelInformation, accountPay, grupo, habitacion`, pero `habitacion.hotel` es `LAZY` y no está en el grafo. Para cualquier participante con habitación asignada, el acceso lanza `LazyInitializationException` (con `open-in-view=false`). El `catch (Exception)` del listener solo registra el error: el correo no sale y nadie se entera. La suite de tests usa mocks, por eso no lo detecta.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  @EntityGraph(attributePaths = {"travelInformation", "accountPay", "grupo", "habitacion"})
  Optional<ParticipantsEntity> findById(UUID id);
  ```
  ```java
  // Después: construir las variables dentro de la lectura y pasar solo datos (record), no entidades
  record DatosCorreo(String email, Map<String,String> variables, boolean adjuntarBoleto) {}
  DatosCorreo datos = tenantRunner.runInTenantContext(tenant, () ->
          dispatcher.prepararDatos(participanteId, evento, tipo));     // lectura + construirVariables
  dispatcher.enviar(datos);                                            // PDF + SES fuera de la tx
  ```
  Alternativa mínima: añadir `"habitacion.hotel"` y `"grupo.maestro"` al `@EntityGraph`.
- **Beneficio Técnico:** el flujo asíncrono deja de depender de que la sesión siga abierta y el envío no retiene conexión.

### [SEVERIDAD: Media] - Reset de `search_path` sin `commit`: PostgreSQL revierte el `SET` al hacer rollback en `close()` (P-02)
- **Estado (2026-11-22):** ✅ **Corregido en código.** `releaseConnection` restaura `autoCommit`, ejecuta `SET search_path TO public` y confirma antes de cerrar; si el reset falla, la conexión se descarta del pool. `getConnection` también limpia la conexión si falla su `SET`. Tests actualizados y un caso nuevo que reproduce el fallo. **Falta:** prueba con PostgreSQL real (`SHOW search_path` tras liberar), porque las pruebas siguen usando conexiones simuladas.
- **Ubicación:** `core/multitenancy/SchemaMultiTenantConnectionProvider.java` (`releaseConnection`)
- **Diagnóstico:** `getConnection` fija `autoCommit=false`. En `releaseConnection` se ejecuta `SET search_path TO public` sobre una conexión con `autoCommit=false` y se cierra sin `commit`. Hikari, al devolver una conexión con estado "sucio", hace `rollback()`, y en PostgreSQL un `SET` (sin `LOCAL`) dentro de una transacción revertida se deshace. El fix puede ser un no-op. `ConnectionPoolSearchPathIsolationTest` y `SchemaMultiTenantConnectionProviderTest` usan conexiones simuladas, así que no lo detectan.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  try (Statement st = connection.createStatement()) { st.execute("SET search_path TO public"); }
  ...
  connection.close();
  ```
  ```java
  // Después
  try (Statement st = connection.createStatement()) { st.execute("SET search_path TO public"); }
  connection.commit();                    // o connection.setAutoCommit(true) antes del SET
  ```
  Añadir una prueba con Testcontainers/PostgreSQL: obtener conexión para `evt_a`, liberarla, obtener otra del pool y verificar `SHOW search_path`.
- **Beneficio Técnico:** convierte una garantía supuesta en una comprobada.

### [SEVERIDAD: Media] - Login: se reintrodujo la enumeración de usuarios y el límite no frena el barrido de correos (P-03)
- **Estado (2026-11-22):** ✅ **Corregido en código.** Usuario inexistente, inactivo y contraseña incorrecta lanzan la misma `BadCredentialsException` (401, "Usuario o contraseña incorrectos"). Se añadió un límite por IP (`login:ip:{ip}`, 20 por minuto). `UserNotRegisteredException` y su handler 404 quedaron sin uso y pueden eliminarse. **Atención:** detrás de NAT corporativo el tope de 20 es compartido, y la IP real depende de `security.rate-limit.trusted-proxies`.
- **Ubicación:** `modulos/auth/services/AuthService.java:~60-75`, `core/exceptions/GlobalExceptionHandler.java` (`UserNotRegisteredException` → 404), `core/exceptions/UserNotRegisteredException.java`
- **Diagnóstico:** cuando el correo no existe, el servicio lanza `UserNotRegisteredException("Usuario no registrado")` con HTTP 404; cuando existe pero la contraseña es incorrecta, `BadCredentialsException` con otro mensaje. Cualquiera puede saber qué correos tienen cuenta. La clave de rate limit es `login:{ip}:{email}`: cada correo nuevo abre un cubo propio, así que el barrido no se limita. El hash ficticio mantiene el tiempo constante, pero el mensaje y el código HTTP delatan el resultado. Si el mensaje distinto es un requisito de UX, debe ser una decisión consciente con un límite por IP.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  if (usuario == null) throw new UserNotRegisteredException("Usuario no registrado");
  if (usuario.getEstado() != 1 || !passwordMatches) throw new BadCredentialsException("Usuario o contraseña incorrectos");
  ```
  ```java
  // Después
  if (usuario == null || usuario.getEstado() == null || usuario.getEstado() != 1 || !passwordMatches) {
      throw new BadCredentialsException("Usuario o contraseña incorrectos");        // 401, mismo mensaje
  }
  // Rate limit adicional por IP (sin email): rateLimitingService.checkAllowed("login:ip:" + clientIp, 20);
  ```
- **Beneficio Técnico:** el endpoint de login deja de servir como oráculo de cuentas y el barrido de correos queda limitado.

### [SEVERIDAD: Media] - Pagos: los bloqueos pesimistas existen pero no se usan, y el índice único puede fallar en tenants con duplicados (P-04)
- **Ubicación:** `modulos/pagos/repositories/AccountPayRepository.java:19-25` (`findByIdForUpdate`, `findByParticipanteIdForUpdate`), `modulos/pagos/services/PayService.java:245-247`, `:369-375`, `:398`, `:466-470`, `resources/db/migration/tenants/V25__unique_index_transaccion_operacion_canal.sql`
- **Diagnóstico:**
  - `resolverCuenta` sigue usando `findById`/`findByParticipanteId` sin bloqueo; los métodos `...ForUpdate` no tienen llamadas. Dos abonos simultáneos leen el mismo `totalAbonado` y solo el `@Version` decide cuál gana, con el `catch (OptimisticLockingFailureException)` fuera del punto donde se dispara (se difiere al flush/commit). `anularAbono` no bloquea la cuenta.
  - `V25` crea un índice único parcial. Si algún tenant ya tiene dos transacciones activas con el mismo número de operación en el mismo canal, la migración falla y `ensureTenantMigrated` bloquea todas las peticiones de ese evento.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  return accountPayRepository.findById(dto.cuentaId()).or(() -> accountPayRepository.findByParticipanteId(dto.cuentaId()))...
  ```
  ```java
  // Después
  return accountPayRepository.findByIdForUpdate(dto.cuentaId())
          .or(() -> accountPayRepository.findByParticipanteIdForUpdate(dto.cuentaId()))
          .orElseThrow(...);
  // anularAbono: obtener la cuenta con findByIdForUpdate(transaccion.getAccountPay().getId()) antes de recalcular.
  ```
  ```sql
  -- Antes de crear el índice (nueva V25 o V25.1): marcar duplicados activos
  UPDATE transacciones t SET notas = COALESCE(notas,'') || ' [duplicado histórico]'
  WHERE estado='ACTIVA' AND numero_operacion IS NOT NULL
    AND id IN (SELECT id FROM (SELECT id, ROW_NUMBER() OVER (PARTITION BY canal_pago_id, lower(numero_operacion) ORDER BY fecha_registro) rn FROM transacciones WHERE estado='ACTIVA') x WHERE rn>1);
  ```
  (decidir con negocio el tratamiento; el ejemplo solo ilustra el paso previo.)
- **Beneficio Técnico:** serializa los abonos de una cuenta y evita que la migración deje un evento inutilizable.

### [SEVERIDAD: Media] - Alta de evento: slug sin validar y colisiones de `tenant_id` (P-05, ex M-15)
- **Ubicación:** `modulos/eventos/dtos/EventoRequestDTO.java:16`, `modulos/eventos/services/EventoService.java:97-165`, `:~395` (`findBySlug(cleanSlug)`), `slugToTenantId`
- **Diagnóstico:** sin cambios respecto a la auditoría anterior. El slug solo tiene `@NotBlank`; `mi-evento`, `mi_evento` y `Mi Evento` generan el mismo `tenant_id` (colisión → 409 genérico); un slug largo genera un `tenant_id` > 63 y se crea y borra la fila; un slug con mayúsculas no es accesible desde el formulario público (que usa `toLowerCase()`). `crearEvento` no es transaccional y, si falla el aprovisionamiento, elimina la fila pero no el esquema.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  @NotBlank(message = "El slug es obligatorio")
  private String slug;
  ```
  ```java
  // Después
  @NotBlank @Size(min = 3, max = 50)
  @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$", message = "Solo minúsculas, números y guiones")
  private String slug;
  // tenantId = "evt_" + slug.replace('-', '_')  (sin colisión porque '_' no es válido en el slug)
  // Compensación: DROP SCHEMA IF EXISTS "evt_x" CASCADE si falla el aprovisionamiento.
  ```
- **Beneficio Técnico:** identificador de esquema único, predecible y siempre válido.

### [SEVERIDAD: Media] - Códigos de viaje antiguos de 5 caracteres siguen vigentes y el límite por documento permite bloquear a un participante (P-06)
- **Ubicación:** `resources/db/migration/tenants/V27__expand_codigo_viaje.sql`, `modulos/viajes/controllers/ViajeController.java` (`viaje:verify:doc`)
- **Diagnóstico:** `V27` solo cambia el tipo de columna a `VARCHAR(10)`; los participantes ya registrados conservan su código de 5 caracteres (~26 bits), que sigue siendo el secreto de actualización. Además, el cubo `viaje:verify:doc:{hash}` limita a 5 intentos por minuto **a nivel global del documento**: un atacante que conozca un DNI puede agotarlo y bloquear al participante real (denegación dirigida).
- **Código Actual vs. Corrección:**
  ```sql
  -- Antes (V27): solo ALTER TYPE
  ```
  ```sql
  -- Después: regenerar los códigos cortos (y notificar a los participantes afectados)
  UPDATE participantes SET codigo_viaje = NULL WHERE length(codigo_viaje) < 10;   -- y reasignar con CredentialCodeGenerator en un job
  ```
  ```java
  // Cubo por documento + IP en lugar de solo documento
  rateLimitingService.checkAllowed("viaje:verify:doc:" + hashDoc(doc) + ":" + ip, 5);
  ```
- **Beneficio Técnico:** elimina los secretos débiles heredados y evita que el límite sirva de arma contra un tercero.

### [SEVERIDAD: Media] - Tokens de staff sin revocación al desactivar o regenerar el PIN (P-07)
- **Ubicación:** `modulos/scanner/services/StaffService.java:130-170`, `core/security/jwt/JwtFilter.java` (rama STAFF), `docker-compose.yml`/`application.properties` (`JWT_EXPIRATION_MS=86400000`)
- **Diagnóstico:** el login de staff emite un JWT de 24 h. Desactivar al staff o regenerar su PIN no invalida el token ya emitido: el filtro solo consulta la denylist por `jti`, y el `token_version` aplica solo a usuarios. Un dispositivo robado o un staff dado de baja conserva acceso (escaneos y descarga de participantes del evento) hasta 24 h.
- **Código Actual vs. Corrección:**
  ```java
  // Antes: claims del staff sin versión
  claims.put("token_type", "STAFF"); ...
  ```
  ```java
  // Después
  claims.put("sv", staff.getTokenVersion());          // columna staff.token_version, +1 al desactivar o regenerar PIN
  // JwtFilter (rama STAFF): comparar con una caché de 30 s igual que UserSessionService.
  // TTL de staff separado: jwt.staff.expiration.ms = 8h (jornada del evento).
  ```
- **Beneficio Técnico:** la baja de un staff surte efecto en segundos y la ventana de un token robado baja de 24 h a una jornada.

### [SEVERIDAD: Media] - Observabilidad declarada pero inactiva y despliegue a `latest` desde `develop` (P-08)
- **Estado (2026-11-22):** ⚠️ **Parcial.** Corregida la parte del workflow: `develop` solo publica las etiquetas por SHA y `develop`; `latest` y el webhook de Portainer quedan solo para `main`. Además se arregló el `if` del webhook, que leía un `env` del propio paso y seguramente nunca se ejecutaba (ahora se disparará en `main` si el secreto existe). **Pendiente:** añadir Actuator, proteger `/actuator/**` y configurar protección de rama o aprobación en GitHub.
- **Ubicación:** `application.properties:17-20` (`management.*`), `pom.xml` (sin `spring-boot-starter-actuator`), `.github/workflows/deploy.yml:3-8`
- **Diagnóstico:** el comentario de `application.properties` dice "Exponer métricas HikariCP", pero el proyecto no incluye Actuator ni Micrometer: `management.endpoints...` no hace nada y no existe `hikaricp.connections.pending`, que era la señal para validar C-05. Por otro lado el workflow se dispara también en `develop` y publica la imagen `:latest` (y llama al webhook de Portainer): una rama de desarrollo puede desplegarse como producción.
- **Código Actual vs. Corrección:**
  ```xml
  <!-- Después -->
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
  ```
  ```properties
  management.endpoints.web.exposure.include=health,metrics
  management.endpoint.health.probes.enabled=true
  ```
  ```yaml
  # deploy.yml: etiquetar por rama
  tags: |
    ${{ secrets.DOCKERHUB_USERNAME }}/zendov-backend:${{ github.sha }}
    ${{ github.ref == 'refs/heads/main' && format('{0}/zendov-backend:latest', secrets.DOCKERHUB_USERNAME) || '' }}
  # y notificar a Portainer solo si github.ref == 'refs/heads/main'
  ```
  Proteger `/actuator/**` con `SCOPE_USER` o red interna (hoy `anyRequest()` ya exige `SCOPE_USER`, que alcanzaría a cualquier organizador).
- **Beneficio Técnico:** hay métricas reales para confirmar los fixes de pool y se evita desplegar `develop` a producción.

### [SEVERIDAD: Media] - Exportación de fotochecks: carga completa en memoria, PDFs con datos personales sin caducidad y executor compartido (P-09)
- **Ubicación:** `modulos/fotochecks/services/BadgeParticipantQueryService.java:~50-85`, `modulos/fotochecks/repositories/BadgeParticipantRepository.java`, `modulos/fotochecks/services/BadgeExportJobService.java:~121` (`@Async`), `shared/services/AlmacenamientoService.java:~527-550` (`subirPdfEfimero`), `modulos/fotochecks/services/BadgePdfRendererService.java:~95-135`
- **Diagnóstico:**
  - `all=true`, `variantId` y `allVariants` cargan **todos** los participantes `COMPLETADO` con su JSON de respuestas, filtran por variante en Java y renderizan todo el PDF en un `ByteArrayOutputStream`. Con el heap por defecto de 512 MB, un evento de varios miles puede provocar `OutOfMemoryError` (la JVM se configura con `-XX:+ExitOnOutOfMemoryError`, así que el contenedor se reinicia). `participantIds` tiene tope (5000), el resto no.
  - `processExportAsync` usa `@Async` sin calificador: toma el único `TaskExecutor`, `notificacionesExecutor` (2-4 hilos, cola 500). Una exportación larga ocupa los hilos de los correos.
  - `subirPdfEfimero` deja el PDF en `exports/badges/{eventId}/{hash}.pdf` en el mismo bucket que sirve `cloudflare.r2.public-url`, con nombres de participantes y códigos QR, sin expiración ni limpieza. El nombre se llama "efímero" pero nunca se borra, y el hash determinista sirve de clave de caché.
  - Los errores se devuelven al cliente con `e.getMessage()` (job y SSE).
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  @Async
  public void processExportAsync(...) { ... participantQueryService.findEligible(request, config) ... }
  ```
  ```java
  // Después
  @Async("badgeExportExecutor")                       // pool propio: 1-2 hilos, cola 20, AbortPolicy → 429/503
  public void processExportAsync(...) { ... }
  // Tope: if (total > MAX_BADGES_POR_EXPORT /*p. ej. 3000*/) throw new BadRequestException("Exporta por grupo o variante");
  // Procesar en lotes de 200 con Pageable y escribir al OutputStream de R2 (multipart) en vez de ByteArray.
  // Bucket separado y privado para exports (sin dominio público) + regla de ciclo de vida de 24 h en R2.
  // Mensajes: guardar errorCode + ref en el job; nunca e.getMessage().
  ```
- **Beneficio Técnico:** la exportación deja de poder tumbar el proceso o competir con los correos, y los datos personales no quedan indefinidamente en un bucket de acceso público.

### [SEVERIDAD: Media] - Participantes y viajes siguen permitiendo la lista completa sin paginar (P-10)
- **Ubicación:** `modulos/participantes/controllers/ParticipantController.java:40-47`, `modulos/participantes/services/ParticipantService.java:147-158`, `modulos/viajes/controllers/ViajeController.java` (`listarViajes` sin `page`), `modulos/eventos/services/EventoParticipantesSyncService.java` (`findAllWithRelations()`)
- **Diagnóstico:** la variante paginada existe, pero sin parámetros `page/size` se devuelve el listado completo con seis `JOIN FETCH`. El recálculo de estados tras editar un evento (cuando N-01 se corrija) también carga todos los participantes de una vez.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  if (page != null || size != null) { return paginado; }
  return ResponseEntity.ok(service.listarTodos());
  ```
  ```java
  // Después: paginación siempre, tope 100; exportaciones masivas por endpoint de export asíncrono
  Pageable p = PageRequest.of(Math.max(0, page != null ? page : 0), Math.min(size != null ? size : 50, 100), SORT_PERMITIDO);
  return ResponseEntity.ok(service.listarTodosPaginado(p));
  // Sync de estados: Slice<ParticipantsEntity> en bloques de 500 con saveAll + flush/clear.
  ```
- **Beneficio Técnico:** el costo por petición deja de crecer con el tamaño del evento; se acota el uso de memoria.

### [SEVERIDAD: Media] - Código de producción moldeado por las pruebas y validadores que fallan abiertos (P-11, ex M-23)
- **Ubicación:** `modulos/boletos/services/BoletoService.java:69`, `modulos/fotochecks/services/FotocheckService.java:109`, `core/multitenancy/TenantFilter.java:45-62`, `core/security/guards/TenantOwnershipGuard.java:42-47`, `modulos/viajes/controllers/ViajeController.java` (ctor con `new RateLimitingService()`), `shared/services/AlmacenamientoService.java:109,123`, `core/multitenancy/SystemMigrationController.java` (ctor alterno), `modulos/participantes/services/FormularioRespuestasValidator.java:413` (`res.cloudinary.com`), múltiples `safeAssetUrlValidator != null && ...`
- **Diagnóstico:** persisten constructores adicionales solo para tests. Algunos incorporan datos de prueba en producción (`new SafeAssetUrlValidator("https://pub-r2.example.com")`, `new TenantMetadataCacheService(null)`), y si un bean llega `null` el código **omite la validación** en lugar de fallar (`safeAssetUrlValidator != null && !isValid(...)`: sin validador, se acepta cualquier URL). El campo `FILE` del formulario público acepta todo `res.cloudinary.com`, proveedor que ya no se usa. `FotocheckService` contiene `safeAssetUrlValidator != null && safeAssetUrlValidator != null` duplicado.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  if (safeAssetUrlValidator != null && !safeAssetUrlValidator.isValid(url)) { throw ...; }
  ```
  ```java
  // Después: dependencia obligatoria, sin null-check
  private final SafeAssetUrlValidator safeAssetUrlValidator;          // @RequiredArgsConstructor
  if (!safeAssetUrlValidator.isValid(url)) { throw new BadRequestException("URL no autorizada"); }
  // Tests: @ExtendWith(MockitoExtension.class) + @InjectMocks; eliminar constructores alternos.
  // FormularioRespuestasValidator: reemplazar la lista "cloudinary + R2" por safeAssetUrlValidator.isValid(url).
  ```
- **Beneficio Técnico:** un fallo de cableado se ve al arrancar y no desactiva controles de seguridad en silencio.

### [SEVERIDAD: Media] - Cuota de almacenamiento: falla abierta, consulta R2 en cada subida y depende del nombre del usuario (P-12)
- **Ubicación:** `shared/services/AlmacenamientoService.java:~644-690` (`calcularAlmacenamientoUsadoPorUsuario`, `validarCuotaAlmacenamiento`), `:~655` y `generarDirectorioUsuario`
- **Diagnóstico:** (a) si `listObjectsV2` falla, el `catch` devuelve 0 bytes y la cuota se considera libre. (b) cada subida lista todos los objetos del prefijo (O(n) en latencia). (c) el prefijo se calcula con `nombre + apellidos + shortId`; al renombrar al usuario (`PUT /usuarios/{id}`) el prefijo cambia: los archivos antiguos dejan de contar para la cuota (se puede evadir renombrando) y el borrado del logo previo se rechaza por "fuera del prefijo" (queda huérfano).
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  } catch (Exception e) { log.warn(...); }
  return totalBytes;     // 0 si falló
  ```
  ```java
  // Después
  } catch (Exception e) { throw new ServiceUnavailableException("No se pudo verificar la cuota; reintenta"); }
  // Prefijo estable: "u/" + userId (sin nombre). Cuota: columna usuarios.bytes_almacenados actualizada en cada subida/borrado.
  ```
- **Beneficio Técnico:** la cuota es una restricción real, barata y estable ante cambios de perfil.

### [SEVERIDAD: Media] - Cookie `Secure=false` por defecto y doble configuración de CORS (P-13)
- **Ubicación:** `application.properties` (`app.cookie.secure=${COOKIE_SECURE:false}`, `app.cookie.same-site=Lax`), `core/security/SecurityConfig.java:~165-185`, `shared/config/WebMvcCorsConfig.java`
- **Diagnóstico:** el compose fuerza `COOKIE_SECURE=true`, pero `application.properties` define `false` por defecto y es el valor que lee `AuthController`: fuera del compose (otro entorno, pruebas, `java -jar`) la cookie de sesión viaja sin `Secure`. `csrf.disable()` sigue activo con `SameSite=Lax`. Existen dos configuraciones de CORS (Security y `WebMvcCorsConfig`) con las mismas listas; la segunda no rechaza `*` con credenciales de forma controlada (Spring lanza una excepción opaca al arrancar) y añade un fallback silencioso a `localhost:5173`. `Idempotency-Key` se permite en CORS pero ningún código lo usa.
- **Código Actual vs. Corrección:**
  ```properties
  # Antes
  app.cookie.secure=${COOKIE_SECURE:false}
  # Después
  app.cookie.secure=${COOKIE_SECURE:true}
  # perfil dev: application-dev.properties con app.cookie.secure=false
  ```
  ```java
  // Eliminar WebMvcCorsConfig (el CorsConfigurationSource de SecurityConfig ya cubre toda la API).
  // Si se mantiene Lax: exigir cabecera personalizada (p. ej. X-Requested-With) o token CSRF en POST/PUT/PATCH/DELETE autenticados por cookie.
  ```
- **Beneficio Técnico:** valores seguros por defecto y una sola fuente de verdad para CORS.

### [SEVERIDAD: Media] - Ninguna prueba contra PostgreSQL real para las garantías críticas de multitenancy (P-14)
- **Ubicación:** `src/test/java/.../ConnectionPoolSearchPathIsolationTest.java`, `SchemaMultiTenantConnectionProviderTest.java`, `TenantDatabaseConstraintsIntegrationTest.java`, `pom.xml` (sin Testcontainers/H2)
- **Diagnóstico:** 620 pruebas pasan, pero `ZendovApplicationTests` mockea el `DataSource` y las pruebas de aislamiento usan proxies de `Connection`. No se prueban en una base real: `search_path` tras liberar la conexión (P-02), índices únicos parciales (V13, V25), `pg_advisory_xact_lock` en asignaciones, consultas `jsonb`/`FILTER`, ni el guard de `TenantRunner` con transacciones reales (N-01). Los dos hallazgos más serios de esta revisión (N-01 y P-02) se habrían detectado con una sola prueba de integración.
- **Código Actual vs. Corrección:**
  ```xml
  <!-- Después -->
  <dependency><groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope></dependency>
  <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-testcontainers</artifactId><scope>test</scope></dependency>
  ```
  ```java
  @Testcontainers @SpringBootTest
  class MultiTenantPostgresIT {
      @Container @ServiceConnection static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16");
      // casos mínimos: editarEvento cambiando módulos; SHOW search_path tras release; abono concurrente; V25 con duplicados.
  }
  ```
  En el workflow, `ubuntu-latest` ya trae Docker.
- **Beneficio Técnico:** valida lo que hoy solo se afirma en comentarios y evita regresiones como N-01.

### [SEVERIDAD: Baja] - DTOs públicos sin límites de longitud (B-01)
- **Ubicación:** `modulos/viajes/dtos/ActualizarViajeDTO.java`, `modulos/viajes/dtos/VerificarViajeDTO.java`, `modulos/eventos/dtos/EventoRequestDTO.java` (`nombre`, `bannerUrl`)
- **Diagnóstico:** el endpoint público `PATCH /viajes/{id}` acepta cadenas de tamaño arbitrario (empresa, vuelo, lugar). `nombre` del evento no tiene `@Size(max=100)`, así que el exceso falla en BD con 409 en lugar de 400.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  String empresaTransporte, String nroVuelo, String lugarLlegada,
  ```
  ```java
  // Después
  @Size(max = 100) String empresaTransporte, @Size(max = 20) String nroVuelo, @Size(max = 150) String lugarLlegada,
  ```
- **Beneficio Técnico:** errores 400 por campo y tamaño acotado de lo que se persiste.

### [SEVERIDAD: Baja] - `tenantId` en respuestas públicas y negativos cacheados tras crear un evento (B-02)
- **Ubicación:** `modulos/eventos/dtos/EventoResponseDTO.java:37`, `core/multitenancy/TenantMetadataCacheService.java:~214-250`
- **Diagnóstico:** `GET /api/v1/eventos/slug/{slug}` sigue devolviendo `tenantId` (nombre del esquema). Además, el resultado negativo se guarda con el mismo TTL de 5 minutos que el positivo y `crearEvento` no lo invalida: si alguien consulta un slug antes de que exista, el formulario público de ese evento devuelve 403 hasta 5 minutos después de crearlo.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  dto.setTenantId(entidad.getTenantId());           // también en la ruta pública
  ```
  ```java
  // Después: DTO público sin tenantId y evicción tras crear
  applicationEventPublisher.publishEvent(new EventoActualizadoEvent(eventoGuardado.getId(), tenantId));   // en crearEvento
  // Caché negativa con TTL de 30 s (segundo Cache<String,Optional> o Expiry personalizada).
  ```
- **Beneficio Técnico:** menos información interna expuesta y sin ventana de indisponibilidad al crear eventos.

### [SEVERIDAD: Baja] - Boletos: plantilla sin caché, endpoint que descarta el PDF y enlace de correo relativo (B-03)
- **Ubicación:** `modulos/boletos/services/BoletoService.java:80`, `:109-130`, `modulos/boletos/controllers/BoletoController.java:44`, `modulos/notificaciones/services/NotificacionDispatcherService.java:73,~320`
- **Diagnóstico:** sin cambios: `setCacheable(false)` re-parsea la plantilla en cada PDF; `POST /boletos/enviar/{id}` genera un PDF que no usa y responde "generado exitosamente"; `frontend.url.boleto` no está definida en ningún perfil, por lo que `{{enlace_boleto}}` apunta a `/api/v1/boletos/preview/{id}` (ruta relativa y autenticada).
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  resolver.setCacheable(false);
  ```
  ```java
  // Después
  resolver.setCacheable(true);
  // enviarBoletoIndividual: validar elegibilidad y publicar CorreoDisparadorEvent(ENTREGA_BOLETO); no renderizar.
  // application.properties: frontend.url.boleto=${FRONTEND_URL_BOLETO}  (obligatoria si el módulo está activo)
  ```
- **Beneficio Técnico:** menos CPU por boleto y enlaces de correo que funcionan.

### [SEVERIDAD: Baja] - Mensajes internos de excepciones devueltos al cliente (B-04, ex B-09)
- **Ubicación:** `modulos/scanner/services/SyncService.java:338`, `shared/services/AlmacenamientoService.java` (`subirPdfEfimero`, `subirPdfGenerado`, `subirArchivoSeguro`), `modulos/fotochecks/services/BadgeExportJobService.java` (`updateJobStatus(..., e.getMessage())`, `sseService.emitError(jobId, e.getMessage())`), `BadgePdfRendererService.java:~140` (`"No se pudo renderizar el PDF...: " + exception.getMessage()`)
- **Diagnóstico:** se devuelven textos de SDK/BD (nombre del bucket, restricciones, rutas) a clientes autenticados y, en el caso de `SyncService`, a la app móvil de staff.
- **Código Actual vs. Corrección:**
  ```java
  // Antes
  "Error interno al procesar escaneo: " + e.getMessage()
  ```
  ```java
  // Después
  String ref = UUID.randomUUID().toString().substring(0, 8);
  log.error("[ref={}] fallo al procesar escaneo", ref, e);
  "Error interno al procesar escaneo (ref " + ref + ")"
  ```
- **Beneficio Técnico:** el cliente recibe una referencia correlacionable, no detalles de infraestructura.

### [SEVERIDAD: Baja] - `pom.xml`: BOM de AWS en 2.25.6, `argLine` dependiente de `~/.m2` y `spring-boot-starter-mail` solo por `jakarta.mail` (B-05)
- **Ubicación:** `pom.xml:~190` (BOM), `pom.xml:232` (`argLine`), `pom.xml:39`
- **Diagnóstico:** se quitó la versión duplicada de `ses`, pero el BOM sigue en `2.25.6` (febrero de 2024) y gobierna `ses` y `s3`. El `argLine` de surefire apunta a `${settings.localRepository}/net/bytebuddy/byte-buddy-agent/1.17.8/...`: falla si el artefacto no está en el repositorio local (en un CI limpio, Maven lo habrá descargado como transitivo de Mockito, pero depende de esa versión). `openpdf` ahora sí se usa (módulo `Badge*`), así que ya no es candidato a eliminar. `spring-boot-starter-mail` sigue cargando autoconfiguración de correo que no se usa.
- **Código Actual vs. Corrección:**
  ```xml
  <!-- Antes -->
  <version>2.25.6</version>   <!-- bom -->
  <argLine>-javaagent:${settings.localRepository}/net/bytebuddy/byte-buddy-agent/1.17.8/byte-buddy-agent-1.17.8.jar -XX:+EnableDynamicAgentLoading</argLine>
  ```
  ```xml
  <!-- Después -->
  <version>${aws.sdk.version}</version>   <!-- 2.3x vigente -->
  <!-- argLine: usar maven-dependency-plugin:properties y -javaagent:${net.bytebuddy:byte-buddy-agent:jar}, o prescindir del agente con -XX:+EnableDynamicAgentLoading -->
  ```
- **Beneficio Técnico:** recibe parches del SDK y no depende del estado de `~/.m2`.

### [SEVERIDAD: Baja] - Endpoint de migraciones exige JWT de usuario además de la clave interna (B-06)
- **Ubicación:** `core/security/SecurityConfig.java` (`/api/v1/admin/**` → `SCOPE_USER`), `core/multitenancy/SystemMigrationController.java`
- **Diagnóstico:** correcto desde seguridad (ya no es `permitAll`), pero un pipeline o un operador sin cuenta de organizador no puede llamarlo, y cualquier organizador autenticado alcanza la ruta y solo queda frenado por la clave y el límite de 5 intentos por IP. Las migraciones ya se ejecutan en el arranque (`multitenancy.migrate-all-on-startup=true`), por lo que el endpoint es redundante.
- **Código Actual vs. Corrección:**
  ```java
  // Antes: @PostMapping("/sync-tenants") accesible a cualquier SCOPE_USER con la clave
  ```
  ```java
  // Después: eliminar el endpoint HTTP y dejar solo TenantStartupMigrator, o mapearlo a otro puerto/red interna:
  management.server.port=9090      // con actuator, solo red interna
  ```
- **Beneficio Técnico:** menos superficie de ataque para una operación que ya corre en el arranque.

---

## 3. Código Basura y Dependencias Obsoletas

### 3.1 Eliminado desde la auditoría anterior (confirmado)
`DatabaseException`, `TipoDocumentoEnum`, ambos `TipoHabitacionEnum`, `shared.enums.MedTransporteEnum`, `JwtUtil.validarToken`, `despacharLote`/`ejecutarDespachoLote`, `CachedModuleConfig`, `AlmacenamientoService.subirArchivo`/`procesarSubidaRecurso`, `PayService.obtenerTarifasTenant`, la rama `pageProy == null` de arqueo, `TransaccionRepository.buscarMovimientos`, la mayoría de los métodos de repositorio sin uso, `application.properties.example`, `thymeleaf-extras-springsecurity6` y `openhtmltopdf-svg-support`.

### 3.2 Aún por eliminar o revisar
| Elemento | Ubicación | Observación |
|---|---|---|
| `ParticipantService.urlToUpdate` (`@Value("${frontend.url.registro.viaje}")`) | `ParticipantService.java:54` | Sin referencias; además obliga a definir la propiedad. |
| `ParticipantService.tenantMigrationService` | `ParticipantService.java:67` | Sin referencias. |
| `ParticipanteRegistroDTO.origenAdmin` | `ParticipantService.java:196-211` | Solo se compara con la sesión; no cambia ningún comportamiento. Quitarlo del contrato o darle un efecto real. |
| `CodigoViajeGenerator` (deprecado) | `modulos/participantes/utils/` | Delega en `CredentialCodeGenerator`; migrar los 2-3 usos y borrar. |
| `TenantMigrationService.getMigratedTenants()` | `core/multitenancy/` | Solo lo usa un test. |
| `ParticipantRepository`: `findByGrupoIsNullWithRelations`, `findByHabitacionIsNullWithRelations`, `findByEstadoGeneral(EstadoGeneralEnum)`, `findAllActiveOrderByCreatedAtAsc()` (sin parámetros) | `ParticipantRepository.java:108,120,171,210` | Sin llamadas en `src/main` (verificar contra tests antes de borrar). |
| `FotocheckController` + `FotocheckService` (493 líneas) | `modulos/fotochecks/` | Deprecados con *sunset* 2027-01-01 y duplican `Badge*`; planificar el retiro y congelar cambios. |
| Rutas duplicadas | `ViajeController` (3 prefijos), `AuthController` (`/auth` y `/api/v1/auth`), `UserController` (`/logo` y `/logo-empresa`, PUT y PATCH), `EventoController` (`publicar`/`publicar-cambios` × POST/PUT) | Mantener una ruta canónica. |
| `WebMvcCorsConfig` | `shared/config/` | Duplica el CORS de `SecurityConfig` (P-13). |
| Cabecera CORS `Idempotency-Key` | `SecurityConfig`, `WebMvcCorsConfig` | Ningún código la lee. |
| `scripts/cleanup_public.sql` | `scripts/` | Script destructivo (`DROP TABLE ... CASCADE`) ya cubierto por la migración `public/V30`; mover a `docs/` con aviso o borrar. |
| Código "legado" `FotocheckService`: `safeAssetUrlValidator != null && safeAssetUrlValidator != null` | `FotocheckService.java:183,185` | Condición duplicada. |

### 3.3 Dependencias (`pom.xml`)
| Dependencia | Estado | Acción |
|---|---|---|
| `openpdf` 1.3.43 | **Ahora se usa** (`BadgePdfRendererService`) | Conservar; actualizar a la versión vigente. |
| `imageio-webp` 3.12.0 | Nueva, usada para transcodificar WebP | Conservar. |
| `owasp-java-html-sanitizer` | Nueva, usada | Conservar. |
| `spring-boot-starter-mail` | Solo se importan clases `jakarta.mail` | Sustituir por `angus-mail` + `jakarta.mail-api`. |
| `spring-boot-starter-thymeleaf` | Solo se usa `SpringTemplateEngine` manual | Valorar `thymeleaf-spring6` en su lugar. |
| `spring-dotenv` | Útil solo en local | Moverlo a perfil `dev`. |
| BOM `awssdk:bom` 2.25.6 | Antiguo | Actualizar (B-05). |
| `spring-boot-starter-actuator` | **Ausente**, y `management.*` está configurado | Añadir (P-08). |
| Testcontainers | **Ausente** | Añadir (P-14). |

---

## 4. Plan de Acción Priorizado

1. **[Inmediato · 0-2 días]**
   1. ✅ **N-01** Corregir `editarEvento` (tx corta + recálculo fuera de la transacción) y añadir su test. Es una regresión que bloquea una función central del panel.
   2. **C-04** Confirmar y completar la rotación de `JWT_SECRET_KEY` y de las credenciales de BD, R2 y AWS; sacar el repositorio de OneDrive.
   3. ✅ **P-01** Añadir `habitacion.hotel` y `grupo.maestro` al `@EntityGraph` (o construir variables dentro de la lectura) y revisar el log por `LazyInitializationException` en producción.
   4. ✅ **P-03** Unificar el error de login (401, mismo mensaje) y añadir límite por IP.
   5. ✅ **P-08 (parcial)** Restringir el despliegue de `latest` a `main`.

2. **[Corto plazo · 1-3 semanas]**
   1. **P-14** Introducir Testcontainers/PostgreSQL con cuatro pruebas: `editarEvento`, `search_path` tras release, abono concurrente y migración V25 con duplicados.
   2. ✅ **P-02** `commit` tras el `SET search_path` en `releaseConnection`.
   3. **P-04** Usar `findByIdForUpdate`/`findByParticipanteIdForUpdate`; preparar V25 para duplicados históricos.
   4. **P-05** Validar slug con `@Pattern` y compensar el esquema al fallar el alta.
   5. **P-06 / P-07** Regenerar códigos de viaje cortos; `token_version` para staff y TTL propio.
   6. **P-09** Executor propio, tope y paginación en exportación de fotochecks; bucket privado con caducidad de 24 h.
   7. **P-10** Paginación obligatoria en participantes y viajes; recálculo por bloques.
   8. **P-12 / P-13** Cuota estable por `userId` y que falle cerrada; `COOKIE_SECURE=true` por defecto; eliminar `WebMvcCorsConfig`.
   9. **P-08** Añadir Actuator y proteger `/actuator/**`.

3. **[Mejora continua]**
   1. **P-11** Un solo constructor por bean, sin `!= null` en validadores; migrar tests a `@InjectMocks`.
   2. Retirar `FotocheckController`/`FotocheckService` antes del *sunset* (2027-01-01) y unificar rutas duplicadas.
   3. Dividir `BadgePdfRendererService` (715 líneas: layout, QR, fuentes, logo), `PayService` (628: tarifas, abonos, arqueo, CSV) y `AlmacenamientoService` (622: uploads, cuota, URLs prefirmadas, PDFs).
   4. B-01…B-06: límites en DTOs, `tenantId` fuera de la respuesta pública, boletos, mensajes de error con referencia, BOM de AWS y endpoint de migraciones.
   5. Pruebas de arquitectura (ArchUnit): "ningún método `@Transactional` llama a `TenantRunner` con otro tenant", "todo controlador con `eventoId` llama a `TenantOwnershipGuard`".

---

## Anexo. Controles confirmados en esta revisión
- Borrado en R2 restringido al prefijo del propietario, sin `..`, solo `afterCommit` y con compensación si falla el guardado del logo.
- `TenantFilter`: lista cerrada de rutas públicas por método y regex; staff validado contra el tenant del token.
- `JwtUtil` exige Base64 ≥256 bits y falla al arrancar; `JwtFilter` degrada a anónimo con token inválido; `token_version` invalida sesiones de usuario tras cambio de contraseña.
- Rate limiting en tres dimensiones para verificación de viaje y login de staff; claves con hash del documento; soporte CIDR de proxies.
- `FormularioRespuestasValidator`: regex con tiempo máximo, límites de campos/profundidad/longitud, comparaciones exactas.
- Asignaciones masivas protegidas con `pg_advisory_xact_lock`; migraciones de tenants con `pg_advisory_lock`, sin `repair()` y con `baseline`/`out-of-order` desactivados por defecto.
- `BadgePdfRendererService` dibuja con OpenPDF (sin HTML/CSS controlado por el cliente); URLs de logos pasan por `SafeAssetUrlValidator`; URLs de descarga prefirmadas con 15 minutos de vigencia.
- Imagen Docker sin root, con `HEALTHCHECK`, capa de dependencias cacheada y `JAVA_OPTS` efectivo; CI ejecuta `./mvnw test` antes de publicar.
