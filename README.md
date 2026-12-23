# Zendov Eventos — Backend API

API REST multi-tenant desarrollada en **Java 21 y Spring Boot 3** que impulsa la plataforma **Zendov Eventos**. Centraliza toda la lógica de negocio, aislamiento de datos por evento, autenticación, formularios dinámicos, pagos y tarifas, gestión de grupos y hospedaje, generación de boletos/fotochecks en PDF con QR, reportes exportables y sincronización *offline-first* con la aplicación móvil de Check-In.

---

## Ecosistema y Proyectos Relacionados

La solución completa está conformada por tres repositorios desacoplados que trabajan integrados sobre un mismo modelo de dominio:

| Componente | Rol en la Plataforma | Stack Principal | Repositorio |
|---|---|---|---|
| **Backend API** *(este repo)* | API REST, arquitectura multi-tenant, seguridad, pagos, generación de PDFs/QR, reportes y sincronización de escaneos. | Java 21, Spring Boot 3.5, PostgreSQL, Flyway, Cloudflare R2, AWS SES | — |
| **Frontend Web** | Landing pública, formulario de inscripción dinámico, constructor visual de formularios y panel administrativo multi-evento. | React 19, TypeScript, Vite 7, Tailwind CSS v4, TanStack Query | [OZAR-FRONTEND](https://github.com/fernandoOS03/OZAR-FRONTEND.git) |
| **App Móvil (Scanner)** | Aplicación para el equipo de Staff enfocada en validación de credenciales QR y entrega de beneficios con soporte *offline-first*. | App móvil de escaneo y sincronización por lotes | [APP-OZAR-EVENT-SCANNER](https://github.com/fernandoOS03/APP-OZAR-EVENT-SCANNER.git) |

```mermaid
flowchart TB
    subgraph Clientes["Capa de Clientes"]
        WEB["Frontend Web\n(OZAR-FRONTEND)"]
        APP["App Móvil Scanner\n(APP-OZAR-EVENT-SCANNER)"]
    end

    subgraph Backend["Zendov Backend API (Spring Boot 3 / Java 21)"]
        SEC["Seguridad\n(JWT, Cookies HttpOnly, CSRF, Rate Limit)"]
        MT["Multi-Tenant\n(TenantFilter + OwnershipGuard)"]
        MOD["14 Módulos de Dominio + Motor PDF / QR / XLSX"]
        SEC --> MT --> MOD
    end

    subgraph Infra["Infraestructura y Servicios Externos"]
        DB[("PostgreSQL / Supabase\n(public + tenant_*)")]
        R2[("Cloudflare R2\n(Archivos y Assets)")]
        SES["Amazon SES\n(Correos Transaccionales)"]
    end

    WEB -->|"HTTPS / REST + Cookies"| SEC
    APP -->|"HTTPS / REST + Bearer JWT\n(Sync Offline-First)"| SEC
    MOD --> DB
    MOD --> R2
    MOD --> SES
```

---

## Historia y Desarrollo del Proyecto

Este proyecto nació como una iniciativa académica inspirada en una necesidad real dentro de la organización de eventos y campamentos de una ONG, donde la operación dependía de múltiples hojas de cálculo separadas para inscripciones, cobranzas, grupos, habitaciones y entregas.

**Evolución del desarrollo:**
El proyecto **se comenzó a construir de manera tradicional (sin asistente de IA)**, diseñando desde cero las bases del dominio, la estructura del backend, las entidades iniciales y los flujos principales. Al llegar aproximadamente al **4to mes de desarrollo**, al evidenciar la magnitud real que estaba tomando la plataforma —especialmente al incorporar aislamiento multi-tenant por esquema, múltiples módulos interconectados, generación de documentos PDF/QR, sincronización móvil y pruebas automatizadas— y lo tardado que resultaría completarlo en solitario de forma manual, **se optó por agilizar el proceso integrando un asistente de IA (Gemini)** en el flujo de trabajo.

A partir de ese punto, Gemini se utilizó como acelerador para iterar más rápido en la implementación de módulos, refactorizaciones, cobertura de pruebas unitarias y de integración, documentación y endurecimiento técnico, manteniendo siempre el control sobre las decisiones de arquitectura y el modelo de dominio.

---

## Stack Tecnológico

| Categoría | Tecnologías |
|---|---|
| **Lenguaje y Framework** | Java 21 (Eclipse Temurin), Spring Boot 3.5.10, Maven (`./mvnw`) |
| **Persistencia y Migraciones** | PostgreSQL (compatible con Supabase), Spring Data JPA, Hibernate (Multi-tenancy `SCHEMA`), HikariCP, Flyway (`public` y `tenants`) |
| **Seguridad** | Spring Security 6, JJWT 0.12.6 (JWT en cookies `HttpOnly` y Bearer para Staff), CSRF (`CookieCsrfTokenRepository`), Rate Limiting por IP, OWASP Java HTML Sanitizer |
| **Caché y Asincronía** | Spring Cache + Caffeine, Spring Application Events |
| **Cloud y Servicios Externos** | Cloudflare R2 (AWS SDK v2 S3) con cuotas por usuario, Amazon SES (AWS SDK v2 SES) |
| **Documentos, QR y Exportación** | OpenHTMLToPDF, OpenPDF, TwelveMonkeys ImageIO WebP, ZXing (QR), Apache POI (`poi-ooxml` para `.xlsx`), Thymeleaf |
| **Observabilidad y API Docs** | Spring Boot Actuator (métricas HikariCP y health probes), SpringDoc OpenAPI / Swagger UI |
| **Testing y Despliegue** | JUnit 5, Spring Boot Test, Testcontainers (PostgreSQL), Docker (multi-stage Alpine sin root), GitHub Actions |

---

## Arquitectura Empleada

El backend sigue una arquitectura de **Monolito Modular orientado a Dominio** combinada con **Multi-Tenancy por Esquema en PostgreSQL** y **Eventos de Dominio internos** para desacoplar módulos.

### 1. Estructura de Capas y Módulos

```text
src/main/java/com/zendov/
├── core/                  # Infraestructura transversal
│   ├── config/            # Configuración Spring, OpenAPI, rutas y health
│   ├── exceptions/        # Manejo global de excepciones y respuestas uniformes
│   ├── multitenancy/      # TenantFilter, TenantContext, ConnectionProvider, Flyway por tenant
│   └── security/          # SecurityConfig, JWT, CSRF, RateLimit, Guards y @RequiresModule (AOP)
├── modulos/               # 14 módulos de dominio autocontenidos (Controller -> Service -> Repository)
│   ├── auth/              # Login, logout, CSRF, gestión de sesión
│   ├── usuarios/          # Cuentas de organizadores y perfiles
│   ├── eventos/           # Ciclo de vida del evento, slug público, banners y módulos activos
│   ├── formularios/       # Campos dinámicos y plantillas de inscripción
│   ├── participantes/     # Registro público/admin, validaciones y estado integral
│   ├── pagos/             # Tarifas, reglas de evaluación, cuentas de cobro, abonos y canales
│   ├── grupos/            # Delegaciones, cupos y asignación manual/automática
│   ├── hoteles/           # Hoteles, habitaciones, aforo y asignación de huéspedes
│   ├── viajes/            # Logística de transporte, verificación y actualización de viaje
│   ├── boletos/           # Emisión de boletos PDF con código QR
│   ├── fotochecks/        # Configuración visual y exportación masiva de credenciales PDF
│   ├── scanner/           # Beneficios, staff, historial de escaneos y sincronización offline
│   ├── reportes/          # Consultas consolidadas y exportación PDF / XLSX / XML
│   └── notificaciones/    # Plantillas y despacho de correos transaccionales
└── shared/                # Eventos de dominio, almacenamiento R2, catálogos, QR y utilidades
```

### 2. Estrategia Multi-Tenant (`SCHEMA`)

Cada evento creado en la plataforma se aprovisiona en su **propio esquema de PostgreSQL** (`tenant_*`), manteniendo el esquema `public` para datos globales (`usuarios`, `eventos`, metadatos).

- **Aislamiento estricto:** `TenantFilter` intercepta cada solicitud, resuelve el tenant (`X-Tenant-ID`, slug o claim del token) y valida la propiedad del recurso mediante `TenantOwnershipGuard` (con caché Caffeine en `TenantMetadataCacheService`) antes de tocar la base de datos del tenant.
- **Enrutamiento dinámico:** `SchemaMultiTenantConnectionProvider` aplica `SET search_path` por conexión en HikariCP y garantiza limpieza al devolver la conexión al pool.
- **Migraciones automatizadas:** Flyway gestiona de forma independiente `db/migration/public` y `db/migration/tenants`. Al iniciar la aplicación, `TenantStartupMigrator` sincroniza automáticamente todos los esquemas de tenants activos.
- **Capacidades por módulo:** La anotación `@RequiresModule` valida mediante AOP que un evento tenga habilitado el módulo solicitado (por ejemplo `PAGOS`, `HOTELES`, `GRUPOS`, `CHECKIN`).

---

## Diagramas de Comportamiento

### 1. Ciclo de Vida de una Petición Multi-Tenant y Seguridad

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant SEC as Security / JWT
    participant TF as TenantFilter
    participant CACHE as Cache (Caffeine)
    participant API as Controller / Service
    participant DB as PostgreSQL

    C->>SEC: Request + Cookie/Bearer + X-Tenant-ID
    SEC->>TF: Valida CORS, CSRF, Rate Limit y JWT
    TF->>CACHE: Resuelve esquema y valida ownership
    alt Tenant inválido o sin permisos
        TF-->>C: 403 Forbidden
    else Tenant válido
        TF->>API: Establece TenantContext y valida @RequiresModule
        API->>DB: SET search_path TO tenant_xxx
        DB-->>API: Datos aislados del esquema
        API-->>C: 200 OK (JSON / PDF / XLSX)
        Note over TF: finally -> TenantContext.clear()
    end
```

### 2. Flujo de Inscripción Pública y Eventos de Dominio

```mermaid
sequenceDiagram
    autonumber
    participant P as Participante
    participant API as ParticipantService
    participant DB as Esquema tenant_*
    participant BUS as Spring Event Bus
    participant PAG as PagosEventListener
    participant NOT as Notificaciones / SES

    P->>API: POST /api/v1/participantes (datos + formulario)
    API->>DB: Valida campos y persiste participante
    API->>BUS: Publica ParticipanteRegistradoEvent
    par Procesamiento desacoplado
        BUS->>PAG: Evalúa tarifa y crea cuenta de cobro
        PAG->>DB: Guarda cuenta y estado contable
    and
        BUS->>NOT: Despacha correo de confirmación / enlace
    end
    API-->>P: 201 Created (código de credencial)
```

### 3. Sincronización *Offline-First* con la App Móvil Scanner

```mermaid
sequenceDiagram
    autonumber
    participant S as App Móvil Staff
    participant AUTH as ScannerController
    participant SYNC as SyncService
    participant DB as Esquema tenant_*

    S->>AUTH: POST /api/v1/scanner/auth (credenciales Staff)
    AUTH-->>S: JWT de Staff (vinculado al tenant)

    Note over S: Antes del evento o al recuperar conexión
    S->>SYNC: GET /api/v1/scanner/sync/download/{eventoId}?since=...
    SYNC->>DB: Consulta participantes, beneficios y entregas
    SYNC-->>S: Snapshot consolidado / incremental

    Note over S: Operación offline: escanea QR y guarda entregas localmente

    S->>SYNC: POST /api/v1/scanner/sync/upload (lote de escaneos)
    SYNC->>DB: Adquiere locks en lote y aplica entregas idempotentes
    SYNC-->>S: Resumen de aplicados, duplicados y conflictos
```

---

## Ejecución Local y Configuración

### Requisitos Previos

- **Java 21** (JDK)
- **PostgreSQL 15+** (o instancia de Supabase)
- **Docker** *(opcional, requerido para ejecutar pruebas de integración con Testcontainers o levantar el contenedor)*

### Variables de Entorno

El proyecto carga automáticamente el archivo `.env` en ejecución local mediante `spring-dotenv`. Copia la plantilla incluida y completa tus credenciales:

```bash
cp .env.example .env
```

Consulta [.env.example](./.env.example) para ver todas las variables necesarias (base de datos, JWT, cookies, CORS, Cloudflare R2 y Amazon SES).

### Comandos Principales

```bash
# Ejecutar la aplicación en modo desarrollo (puerto por defecto: 8081)
./mvnw spring-boot:run

# Ejecutar la suite completa de pruebas unitarias e integración
./mvnw test

# Compilar el paquete JAR para producción
./mvnw clean package -DskipTests
```

### Ejecución con Docker

```bash
# Construir la imagen multi-stage
docker build -t zendov-backend:local .

# Levantar con docker-compose (requiere .env configurado)
docker compose up -d
```

### Documentación OpenAPI / Swagger

Para habilitar la interfaz interactiva de Swagger en desarrollo local, configura `SWAGGER_ENABLED=true` en tu `.env` y accede a:

- Swagger UI: `http://localhost:8081/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8081/v3/api-docs`
- Health Check: `http://localhost:8081/api/v1/health`
