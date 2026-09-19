# Informe Técnico: Módulo Scanner (Ozar Events Scanner)

Este documento especifica de forma clara la separación entre los **Endpoints que la App Móvil consume** durante la operación en evento y los **Endpoints de Administración Web**, detallando los bodies de solicitud, estructuras de respuesta, validaciones y modelos de datos.

---

## 📱 1. Endpoints que la App Móvil Consume

Durante la jornada del evento, la aplicación móvil *Ozar Events Scanner* opera consumiendo exactamente los siguientes 3 endpoints:

```
                  ┌─────────────────────────────────────────┐
                  │          App Móvil Scanner              │
                  └────────────────────┬────────────────────┘
                                       │
            1. POST /api/v1/scanner/auth  │ (Login Staff con DNI + PIN)
                                       ▼
    2. GET /api/v1/scanner/eventos/{eventoId}/beneficios/activos (Carga Beneficios)
                                       ▼
            3. POST /api/v1/scanner/escaneos (Entrega / Escaneo QR en Vivo)
```

---

### Endpoint Móvil #1: Login del Operador (Staff)
- **Método**: `POST`
- **Ruta**: `/api/v1/scanner/auth`
- **Acceso**: Público (Sin Token previo)
- **Headers**: `Content-Type: application/json`

#### 📥 Body que Recibe (Request Body):
```json
{
  "documentoIdentidad": "12345678",
  "pinAcceso": "654321"
}
```
- **Campos esperados**:
  - `documentoIdentidad` (`String`): Documento del operador de staff.
  - `pinAcceso` (`String`): PIN numérico autogenerado de 6 dígitos.

#### 📤 Respuesta que Envia (Response 200 OK):
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9.eyJzdWJqZWN0IjoiMTIzNDU2NzgiLCJzdGFmZklkIjoiM2ZhODVmNjQtNTcxNy00NTYyLWIzZmMtMmM5NjNmNjZhZmE2IiwiZXZlbnRvSWQiOiI4ZjNlMmExYi00YzVkLTZlN2YtOGE5Yi0wYzFkMmUzZjRhNWIiLCJ0ZW5hbnRJZCI6InRlbmFudF9jb25ncmVzb18yMDI2Iiwicm9sIjoiU0NBTk5FUiJ9...",
  "staff": {
    "staffId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "nombreCompleto": "Carlos Pérez",
    "documentoIdentidad": "12345678",
    "evento": {
      "eventoId": "8f3e2a1b-4c5d-6e7f-8a9b-0c1d2e3f4a5b",
      "nombre": "Congreso Internacional 2026",
      "slug": "congreso-2026",
      "tenantId": "tenant_congreso_2026"
    }
  }
}
```

---

### Endpoint Móvil #2: Cargar Beneficios Activos del Evento
- **Método**: `GET`
- **Ruta**: `/api/v1/scanner/eventos/{eventoId}/beneficios/activos`
- **Acceso**: Requiere Token JWT (`Authorization: Bearer <token>`)
- **Body que Recibe**: Ninguno (vacío)

#### 📤 Respuesta que Envia (Response 200 OK):
```json
[
  {
    "id": "b1c2d3e4-f5a6-7b8c-9d0e-1f2a3b4c5d6e",
    "nombre": "Kit de Bienvenida",
    "orden": 1,
    "estado": true,
    "eventoId": "8f3e2a1b-4c5d-6e7f-8a9b-0c1d2e3f4a5b",
    "eventoNombre": "Congreso Internacional 2026"
  },
  {
    "id": "f9e8d7c6-b5a4-3f2e-1d0c-9b8a7f6e5d4c",
    "nombre": "Almuerzo Día 1",
    "orden": 2,
    "estado": true,
    "eventoId": "8f3e2a1b-4c5d-6e7f-8a9b-0c1d2e3f4a5b",
    "eventoNombre": "Congreso Internacional 2026"
  }
]
```

---

### Endpoint Móvil #3: Registrar Escaneo / Entrega de Beneficio (QR)
- **Método**: `POST`
- **Ruta**: `/api/v1/scanner/escaneos`
- **Acceso**: Requiere Token JWT (`Authorization: Bearer <token>`)
- **Headers**: `Content-Type: application/json`

#### 📥 Body que Recibe (Request Body):
```json
{
  "beneficioId": "b1c2d3e4-f5a6-7b8c-9d0e-1f2a3b4c5d6e",
  "documentoIdentidad": "12345678",
  "codigoViaje": "AB123",
  "participanteId": "e4f5a6b7-c8d9-0e1f-2a3b-4c5d6e7f8a9b"
}
```
*Nota: El participante puede ser identificado enviando `participanteId`, `documentoIdentidad` o `codigoViaje` extraído del código QR.*

#### 📤 Respuesta que Envia - Entrega Exitosa (Response 201 Created):
```json
{
  "escaneoId": "d1e2f3a4-b5c6-7d8e-9f0a-1b2c3d4e5f6a",
  "participanteId": "e4f5a6b7-c8d9-0e1f-2a3b-4c5d6e7f8a9b",
  "participanteNombreCompleto": "Juan Gabriel Pérez Morales",
  "documentoIdentidad": "12345678",
  "beneficioId": "b1c2d3e4-f5a6-7b8c-9d0e-1f2a3b4c5d6e",
  "beneficioNombre": "Kit de Bienvenida",
  "yaEntregadoPreviamente": false,
  "mensaje": "Beneficio entregado exitosamente a Juan Gabriel Pérez Morales",
  "fechaEscaneo": "2026-08-25T10:15:30",
  "staffNombre": "Carlos Pérez"
}
```

#### 📤 Respuesta que Envia - Alerta de Doble Entrega (Ya Escaneado Previamente):
```json
{
  "escaneoId": "d1e2f3a4-b5c6-7d8e-9f0a-1b2c3d4e5f6a",
  "participanteId": "e4f5a6b7-c8d9-0e1f-2a3b-4c5d6e7f8a9b",
  "participanteNombreCompleto": "Juan Gabriel Pérez Morales",
  "documentoIdentidad": "12345678",
  "beneficioId": "b1c2d3e4-f5a6-7b8c-9d0e-1f2a3b4c5d6e",
  "beneficioNombre": "Kit de Bienvenida",
  "yaEntregadoPreviamente": true,
  "mensaje": "ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente el 2026-08-25T09:30:00 por Carlos Pérez",
  "fechaEscaneo": "2026-08-25T09:30:00",
  "staffNombre": "Carlos Pérez"
}
```

---

## 💻 2. Endpoints de Administración Web (Panel Admin)

Estos endpoints son utilizados exclusivamente por el panel administrativo web para configurar el evento y monitorear la matriz en tiempo real.

| Método | Ruta | Descripción | Body que Recibe | Respuesta |
| :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/scanner/eventos/{eventoId}/staff` | Registrar nuevo miembro del staff | `{ "documentoIdentidad": "...", "nombreCompleto": "..." }` | `CrearStaffResponseDTO` (incluye `pinGenerado`) |
| `GET` | `/api/v1/scanner/eventos/{eventoId}/staff` | Listar staff registrado para el evento | Ninguno | Lista de `StaffResponseDTO` (con PIN y estado) |
| `POST` | `/api/v1/scanner/eventos/{eventoId}/beneficios` | Crear un beneficio | `{ "nombre": "...", "orden": 1 }` | `BeneficioResponseDTO` |
| `GET` | `/api/v1/scanner/eventos/{eventoId}/beneficios` | Listar todos los beneficios | Ninguno | Lista de `BeneficioResponseDTO` |
| `PUT` | `/api/v1/scanner/beneficios/{id}` | Editar nombre, orden o estado | `{ "nombre": "...", "orden": 1, "estado": true }` | `BeneficioResponseDTO` |
| `DELETE` | `/api/v1/scanner/beneficios/{id}` | Desactivar beneficio (Borrado Lógico) | Ninguno | `204 No Content` |
| `GET` | `/api/v1/admin/eventos/{eventoId}/historial` | Matriz completa de escaneos y participantes | Ninguno | Lista de `ParticipanteHistorialDTO` con `beneficios_estado` |

---

## 🗄️ 3. Resumen de Tablas y Esquemas

- **Esquema `public`**:
  - `staff`: (`id`, `documento_identidad`, `pin_acceso`, `pin_plano`, `nombre_completo`, `evento_id`, `estado_activo`)
  - `beneficios`: (`id`, `nombre`, `orden`, `estado`, `evento_id`)
  - `escaneos`: (`id`, `participante_id`, `beneficio_id`, `staff_id`, `fecha_escaneo`, `estado`)
- **Esquema Tenant (`tenant_xxx`)**:
  - `participantes`: (`id`, `respuestas_dinamicas`, `codigo_viaje`, `estado_general`)
