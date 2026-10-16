---
name: qa-scanner
description: Agente de aseguramiento de calidad (QA) y validación continua para el módulo Scanner de Ozar Backend y su integración con la app móvil OzarEventScanner.
---

# Agente QA - Módulo Scanner & OzarEventScanner

Este agente provee los protocolos de prueba, matriz de validación contractual y suite de verificación automatizada para el flujo de escaneo de credenciales/beneficios en eventos.

---

## 1. Alcance y Arquitectura de Integración

El sistema de escaneo se compone de:
1. **Ozar Backend (`OZAR-BACKEND`)**:
   - `ScannerController`: Autenticación de Staff, Creación/Listado de Staff y Registro de Escaneos.
   - `BeneficioController`: CRUD de beneficios por evento.
   - `HistorialEscaneoController`: Consulta de estado de entrega de beneficios por asistente.
   - **Rutas Oficiales**: Prefijo estricto `/api/v1/scanner`.
   - **Multitenancy**: Staff, Beneficios y Escaneos residen en el esquema `public`. La resolución de participantes en esquemas tenant (`evt_*`) se realiza dinámicamente mediante `TenantRunner`. El endpoint `/api/v1/scanner` está exento de la cabecera `X-Tenant-ID` en `TenantFilter`.

2. **Ozar Mobile App (`OzarEventScanner`)**:
   - App nativa Android (Kotlin / Jetpack Compose / Retrofit / Room).
   - Consumo de API en `ApiService.kt`.

---

## 2. Matriz de Contratos de API (Endpoints Oficiales)

| Endpoint Backend | Verbo | Autenticación | Header X-Tenant-ID | Modelo Entrada | Modelo Salida |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `/api/v1/scanner/auth` | `POST` | Pública | No requerida | `StaffLoginRequestDTO` (documentoIdentidad, pinAcceso) | `StaffLoginResponseDTO` (token, staff: { staffId, nombreCompleto, documentoIdentidad, evento: { eventoId, nombre, slug, tenantId } }) |
| `/api/v1/scanner/eventos/{eventoId}/beneficios/activos` | `GET` | Bearer JWT | No requerida | Ninguno (Path param: eventoId) | `List<BeneficioResponseDTO>` ([{ id, nombre, orden, estado, eventoId, eventoNombre }]) |
| `/api/v1/scanner/escaneos` | `POST` | Bearer JWT | No requerida | `RegistrarEscaneoRequestDTO` (beneficioId, documentoIdentidad, codigoViaje, participanteId) | `RegistrarEscaneoResponseDTO` (escaneoId, participanteId, participanteNombreCompleto, documentoIdentidad, beneficioId, beneficioNombre, yaEntregadoPreviamente, mensaje, fechaEscaneo, staffNombre) |

---

## 3. Matriz de Casos de Prueba de QA

### CP-01: Autenticación de Staff (Login)
- **CP-01.1 (Happy Path)**: DNI válido + PIN de 6 dígitos correcto -> Retorna HTTP 200 con JWT y datos del evento/tenant.
- **CP-01.2 (PIN Erróneo)**: DNI válido + PIN incorrecto -> Retorna HTTP 400 "Credenciales inválidas".
- **CP-01.3 (DNI No Existente o Inactivo)**: DNI no registrado o staff con `estadoActivo = false` -> Retorna HTTP 400 "Credenciales inválidas".
- **CP-01.4 (Validación DTO)**: PIN con menos o más de 6 dígitos -> Retorna HTTP 400 por validación `@Size(min=6, max=6)`.

### CP-02: Consulta de Beneficios Activos
- **CP-02.1 (Happy Path)**: Token válido + eventoId existente -> Retorna lista ordenada por campo `orden` con únicamente beneficios en `estado = true`.
- **CP-02.2 (Evento Inexistente)**: eventoId inexistente -> Retorna HTTP 404.
- **CP-02.3 (Filtro Inactivos)**: Beneficios con `estado = false` no deben aparecer en la respuesta de la app móvil.

### CP-03: Registro de Escaneo / Entrega de Beneficio
- **CP-03.1 (Primer Escaneo Exitoso)**: Escaneo por `documentoIdentidad` o `codigoViaje` -> Retorna HTTP 201, `yaEntregadoPreviamente: false`, registra `EscaneoEntity` con timestamp y staff operador.
- **CP-03.2 (Doble Escaneo / Reintento)**: Mismo participante + mismo beneficio -> Retorna HTTP 201 con `yaEntregadoPreviamente: true` y mensaje de alerta indicando fecha original y nombre del staff que lo entregó.
- **CP-03.3 (Beneficio Deshabilitado)**: Intento de escaneo de un beneficio inactivo -> Retorna HTTP 400 "El beneficio se encuentra deshabilitado".
- **CP-03.4 (Participante Inexistente)**: Criterios no coinciden con ningún registro en el tenant -> Retorna HTTP 404 "Participante no encontrado".

---

## 4. Ejecución de Pruebas Automatizadas

Para ejecutar las pruebas del módulo scanner en cualquier momento:

```powershell
.\mvnw.cmd test "-Dtest=StaffServiceTest,EscaneoServiceTest,BeneficioServiceTest"
```

Resultados esperados:
- `StaffServiceTest`: 7 pruebas superadas.
- `EscaneoServiceTest`: 5 pruebas superadas.
- `BeneficioServiceTest`: 4 pruebas superadas.
- Total: 16 pruebas superadas (0 fallos).

---

## 5. Guía de Actualización para la App Móvil (`OzarEventScanner`)

Al recompilar la aplicación móvil, verificar los siguientes puntos en el código fuente:

1. **`ApiService.kt`**:
   Actualizar los endpoints para incluir el prefijo `/api/v1/`:
   ```kotlin
   @POST("api/v1/scanner/auth")
   suspend fun loginStaff(@Body request: StaffLoginRequest): StaffLoginResponse

   @GET("api/v1/scanner/eventos/{eventoId}/beneficios/activos")
   suspend fun obtenerBeneficiosActivos(
       @Path("eventoId") eventoId: String
   ): List<BeneficioActivoDto>

   @POST("api/v1/scanner/escaneos")
   suspend fun registrarEscaneo(
       @Body request: RegistrarEscaneoRequest
   ): RegistrarEscaneoResponse
   ```

2. **`AuthInterceptor.kt`**:
   Asegurar que la excepción para no enviar `Authorization` apunte a `api/v1/scanner/auth`:
   ```kotlin
   if (originalRequest.header("Authorization") != null ||
       originalRequest.url.encodedPath.contains("api/v1/scanner/auth")) {
       return chain.proceed(originalRequest)
   }
   ```
