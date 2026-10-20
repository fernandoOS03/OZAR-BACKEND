package com.zendov.core.multitenancy;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TenantMigrationService {

    private static final String SCRIPT_INICIAL = "V1__init_tenant.sql";
    private static final Pattern PATTERN_VERSION = Pattern.compile("^V(\\d+(?:[_.]\\d+)*)__.*\\.sql$");
    private static final Pattern VALID_TENANT_ID = Pattern.compile("^[a-z][a-z0-9_]{0,62}$");

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();

    @Value("${multitenancy.tenant.migration-locations:classpath:db/migration/tenants}")
    private String tenantMigrationLocations;

    private static record MigrationInfo(int rank, String version, String description, String scriptName,
            String content) {
    }

    private static final Pattern PATTERN_VERSION_DESC = Pattern.compile("^V(\\d+(?:[_.]\\d+)*)__(.*)\\.sql$");

    private final java.util.concurrent.ConcurrentHashMap<String, Object> tenantLocks = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<String> migratedTenants = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private List<MigrationInfo> cachedMigrations = new java.util.ArrayList<>();
    private String cachedConsolidatedSql;
    private String cachedMaxVersion = "0";
    private Boolean cachedTieneIncrementales;

    public TenantMigrationService(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void init() {
        try {
            cargarTodasLasMigraciones();
            this.cachedTieneIncrementales = verificarMigracionesIncrementales(this.cachedMaxVersion);
            log.info(
                    "[TenantMigration] {} migraciones consolidadas pre-cargadas (versión máx: {}, script total: {} bytes)",
                    cachedMigrations.size(), cachedMaxVersion,
                    cachedConsolidatedSql != null ? cachedConsolidatedSql.length() : 0);
        } catch (Exception e) {
            log.warn("[TenantMigration] No se pudieron pre-cargar las migraciones: {}", e.getMessage(), e);
        }
    }

    public Set<String> getMigratedTenants() {
        return Collections.unmodifiableSet(migratedTenants);
    }

    public boolean isTenantMigrated(String tenantId) {
        return tenantId != null && migratedTenants.contains(tenantId);
    }

    /**
     * Garantiza que el esquema del tenant esté creado y migrado de forma
     * thread-safe (Lazy Migration).
     * Si el esquema no ha sido migrado durante esta sesión, ejecuta
     * initDatabaseForTenant exactamente una vez.
     */
    public void ensureTenantMigrated(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }

        if (!VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }

        if (migratedTenants.contains(tenantId)) {
            return;
        }

        Object lock = tenantLocks.computeIfAbsent(tenantId, k -> new Object());
        synchronized (lock) {
            if (!migratedTenants.contains(tenantId)) {
                initDatabaseForTenant(tenantId);
                migratedTenants.add(tenantId);
            }
        }
    }

    /**
     * Inicializa el esquema del tenant.
     *
     * <p>
     * <b>Fast-path (esquema nuevo):</b> Ejecuta directamente las sentencias DDL
     * pre-cargadas en memoria y la inserción del historial Flyway en una sola
     * transacción JDBC.
     * Evita el arranque del framework Flyway y la lectura síncrona de disco en cada
     * petición.
     * </p>
     *
     * <p>
     * <b>Fallback (esquema existente):</b> Migración incremental estándar con
     * Flyway.
     * </p>
     */
    public void initDatabaseForTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }
        if (!VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }

        if (migratedTenants.contains(tenantId)) {
            return;
        }
        Object lock = tenantLocks.computeIfAbsent(tenantId, k -> new Object());
        synchronized (lock) {
            if (!VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }

        if (migratedTenants.contains(tenantId)) {
                return;
            }
            long inicio = System.currentTimeMillis();
            if (!esTenantInicializado(tenantId)) {
                provisionarEsquemaNuevo(tenantId);

                boolean tieneIncrementales = (cachedTieneIncrementales != null)
                        ? cachedTieneIncrementales
                        : verificarMigracionesIncrementales(cachedMaxVersion);

                if (tieneIncrementales) {
                    crearFlyway(tenantId).migrate();
                }
                log.info("[TenantMigration] Fast-path: esquema '{}' creado y registrado en {} ms",
                        tenantId, System.currentTimeMillis() - inicio);
            } else {
                migrarEsquemaExistente(tenantId);
            }
            migratedTenants.add(tenantId);
        }
    }

    /**
     * Crea el esquema, ejecuta todas las DDLs e inserta la totalidad de migraciones
     * en flyway_schema_history en una sola transacción JDBC a la base de datos.
     */
    private void provisionarEsquemaNuevo(String tenantId) {
        if (cachedConsolidatedSql == null) {
            cargarTodasLasMigraciones();
        }

        String flywayHistorySql = generarFlywayHistorySql(tenantId);

        // Primero crear el schema en una conexión separada (DDL sin transacción)
        try (Connection conn = dataSource.getConnection();
                Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\"");
        } catch (Exception e) {
            log.error("[TenantMigration] Error al crear el schema '{}': {}", tenantId, e.getMessage(), e);
            throw new IllegalStateException(
                    "No se pudo crear el schema del tenant '" + tenantId + "': " + e.getMessage(), e);
        }

        // Ejecutar todo el DDL consolidado + flyway_schema_history en una sola
        // transacción
        String sql = "SET LOCAL search_path TO \"" + tenantId + "\";\n"
                + cachedConsolidatedSql + "\n"
                + flywayHistorySql;

        try (Connection connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
                connection.commit();
                log.debug("[TenantMigration] Script consolidado ejecutado exitosamente en schema '{}'", tenantId);
            } catch (Exception e) {
                connection.rollback();
                log.error("[TenantMigration] Error al ejecutar el script consolidado para el tenant '{}': {}",
                        tenantId, e.getMessage(), e);
                throw new IllegalStateException(
                        "No se pudo ejecutar el script consolidado del tenant '" + tenantId + "': " + e.getMessage(),
                        e);
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("[TenantMigration] Error de conexión al provisionar tenant '{}': {}", tenantId, e.getMessage(),
                    e);
            throw new IllegalStateException(
                    "No se pudo ejecutar el script consolidado del tenant '" + tenantId + "': " + e.getMessage(), e);
        }
    }

    /**
     * Ruta estándar de Flyway para esquemas existentes (migración incremental).
     */
    private void migrarEsquemaExistente(String tenantId) {
        log.info("[TenantMigration] Fallback Flyway estándar para el tenant: '{}'", tenantId);
        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\"");
        asegurarEsquemaValido(tenantId);
        Flyway flyway = crearFlyway(tenantId);
        flyway.migrate();
        log.info("[TenantMigration] Esquema del tenant '{}' migrado exitosamente.", tenantId);
    }

    private Flyway crearFlyway(String tenantId) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(tenantMigrationLocations)
                .schemas(tenantId)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .createSchemas(true)
                .outOfOrder(true)
                .load();
    }

    /**
     * Determina si el esquema ya fue inicializado (tiene flyway_schema_history o
     * tablas).
     * Consulta la caché de catálogo (to_regclass), no information_schema, para ser
     * rápido.
     */
    private boolean esTenantInicializado(String tenantId) {
        try {
            Boolean conParticipantes = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.participantes') IS NOT NULL",
                    Boolean.class, tenantId);
            Boolean conGrupos = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.grupos') IS NOT NULL",
                    Boolean.class, tenantId);
            Boolean conHoteles = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.hoteles') IS NOT NULL",
                    Boolean.class, tenantId);
            return Boolean.TRUE.equals(conParticipantes) && Boolean.TRUE.equals(conGrupos)
                    && Boolean.TRUE.equals(conHoteles);
        } catch (Exception e) {
            log.warn("[TenantMigration] No se pudo verificar el estado del esquema '{}'. Se asume no inicializado: {}",
                    tenantId, e.getMessage());
            return false;
        }
    }

    private synchronized void cargarTodasLasMigraciones() {
        try {
            Resource[] recursos = resourceResolver.getResources(rutaBase() + "/V*.sql");
            List<Resource> listaRecursos = new java.util.ArrayList<>();
            for (Resource r : recursos) {
                if (r.getFilename() != null && PATTERN_VERSION.matcher(r.getFilename()).matches()) {
                    listaRecursos.add(r);
                }
            }
            listaRecursos.sort(
                    (r1, r2) -> compararVersiones(versionArchivo(r1.getFilename()), versionArchivo(r2.getFilename())));

            List<MigrationInfo> migraciones = new java.util.ArrayList<>();
            StringBuilder sbSql = new StringBuilder();
            String maxVer = "0";
            int rank = 1;

            for (Resource recurso : listaRecursos) {
                String filename = recurso.getFilename();
                String version = versionArchivo(filename);
                String desc = descripcionArchivo(filename);
                String sqlContent;
                try (InputStream in = recurso.getInputStream()) {
                    sqlContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                migraciones.add(new MigrationInfo(rank++, version, desc, filename, sqlContent));
                sbSql.append("\n-- >>> INICIO ").append(filename).append(" <<<\n")
                        .append(sqlContent)
                        .append("\n-- >>> FIN ").append(filename).append(" <<<\n");
                if (compararVersiones(version, maxVer) > 0) {
                    maxVer = version;
                }
            }

            this.cachedMigrations = migraciones;
            this.cachedConsolidatedSql = sbSql.toString();
            this.cachedMaxVersion = maxVer;
        } catch (IOException e) {
            log.error("[TenantMigration] Error al cargar migraciones de tenant: {}", e.getMessage(), e);
            throw new IllegalStateException("Error al cargar migraciones de tenant", e);
        }
    }

    private String generarFlywayHistorySql(String tenantId) {
        StringBuilder sb = new StringBuilder();
        sb.append("\nCREATE TABLE IF NOT EXISTS \"").append(tenantId).append("\".flyway_schema_history (\n")
                .append("    installed_rank INT NOT NULL PRIMARY KEY,\n")
                .append("    version VARCHAR(50),\n")
                .append("    description VARCHAR(200) NOT NULL,\n")
                .append("    type VARCHAR(20) NOT NULL,\n")
                .append("    script VARCHAR(1000) NOT NULL,\n")
                .append("    checksum INT,\n")
                .append("    installed_by VARCHAR(100) NOT NULL,\n")
                .append("    installed_on TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,\n")
                .append("    execution_time INT NOT NULL,\n")
                .append("    success BOOLEAN NOT NULL\n")
                .append(");\n");

        if (!cachedMigrations.isEmpty()) {
            sb.append("INSERT INTO \"").append(tenantId).append("\".flyway_schema_history\n")
                    .append("(installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)\n")
                    .append("VALUES\n");
            for (int i = 0; i < cachedMigrations.size(); i++) {
                MigrationInfo m = cachedMigrations.get(i);
                if (i > 0)
                    sb.append(",\n");
                sb.append("(")
                        .append(m.rank()).append(", ")
                        .append("'").append(m.version()).append("', ")
                        .append("'").append(m.description().replace("'", "''")).append("', ")
                        .append("'SQL', ")
                        .append("'").append(m.scriptName().replace("'", "''")).append("', ")
                        .append("NULL, CURRENT_USER, 1, TRUE)");
            }
            sb.append("\nON CONFLICT (installed_rank) DO NOTHING;\n");
        }
        return sb.toString();
    }

    private static String descripcionArchivo(String nombre) {
        if (nombre == null)
            return "migration";
        Matcher m = PATTERN_VERSION_DESC.matcher(nombre);
        if (m.matches()) {
            return m.group(2).replace('_', ' ');
        }
        return "migration";
    }

    /**
     * Indica si existen archivos de migración con versión superior a
     * {@code versionBaseline},
     * que deberían aplicarse con Flyway estándar tras el baseline de un esquema
     * nuevo.
     */
    private boolean verificarMigracionesIncrementales(String versionBaseline) {
        try {
            Resource[] recursos = resourceResolver.getResources(rutaBase() + "/V*.sql");
            for (Resource recurso : recursos) {
                String versionArchivo = versionArchivo(recurso.getFilename());
                if (versionArchivo != null && compararVersiones(versionArchivo, versionBaseline) > 0) {
                    return true;
                }
            }
        } catch (IOException e) {
            log.warn("[TenantMigration] No se pudieron listar las migraciones incrementales: {}", e.getMessage());
        }
        return false;
    }

    private String rutaBase() {
        String location = tenantMigrationLocations;
        if (location.endsWith("/")) {
            location = location.substring(0, location.length() - 1);
        }
        return location;
    }

    private static String versionArchivo(String nombre) {
        if (nombre == null) {
            return null;
        }
        Matcher m = PATTERN_VERSION.matcher(nombre);
        return m.matches() ? m.group(1) : null;
    }

    private static int compararVersiones(String a, String b) {
        String[] pa = a.split("[_.]");
        String[] pb = b.split("[_.]");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    /**
     * Verifica si el esquema del tenant fue previamente baselineado de forma
     * incompleta
     * (por ejemplo, si faltan tablas clave como 'grupos' u 'hoteles').
     * Si detecta esta inconsistencia, ejecuta la creación de tablas faltantes.
     */
    private void asegurarEsquemaValido(String tenantId) {
        try {
            Boolean conPart = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.participantes') IS NOT NULL", Boolean.class, tenantId);
            Boolean conGrup = jdbcTemplate.queryForObject("SELECT to_regclass(quote_ident(?) || '.grupos') IS NOT NULL",
                    Boolean.class, tenantId);
            Boolean conHot = jdbcTemplate.queryForObject("SELECT to_regclass(quote_ident(?) || '.hoteles') IS NOT NULL",
                    Boolean.class, tenantId);
            int count = (Boolean.TRUE.equals(conPart) ? 1 : 0) + (Boolean.TRUE.equals(conGrup) ? 1 : 0)
                    + (Boolean.TRUE.equals(conHot) ? 1 : 0);

            if (count < 3) {
                log.warn(
                        "[TenantMigration] El tenant '{}' no contiene todas las tablas principales (encontradas: {}/3). Reparando esquema...",
                        tenantId, count);
                provisionarEsquemaNuevo(tenantId);
            }
        } catch (Exception ex) {
            log.warn("[TenantMigration] No se pudo verificar la integridad del esquema '{}': {}", tenantId,
                    ex.getMessage());
        }
    }

    public void migrateAllTenants() {
        try {
            Set<String> schemas = new HashSet<>(
                    jdbcTemplate.queryForList("SELECT nspname FROM pg_namespace WHERE nspname LIKE 'evt_%'",
                            String.class));

            try {
                List<String> eventTenants = jdbcTemplate.queryForList(
                        "SELECT DISTINCT tenant_id FROM public.eventos WHERE tenant_id IS NOT NULL AND tenant_id != '' AND tenant_id != 'public'",
                        String.class);
                schemas.addAll(eventTenants);
            } catch (Exception ex) {
                log.warn("No se pudieron leer tenant_id de la tabla eventos: {}", ex.getMessage());
            }

            for (String schema : schemas) {
                if (schema == null || !VALID_TENANT_ID.matcher(schema).matches()) {
                    throw new IllegalArgumentException("Identificador de tenant inválido en migración global: " + schema);
                }
                try {
                    initDatabaseForTenant(schema);
                } catch (Exception ex) {
                    log.error("Error en migración para schema '{}': {}", schema, ex.getMessage(), ex);
                }
            }
        } catch (Exception e) {
            log.error("Error al intentar migrar schemas de tenants existentes: {}", e.getMessage(), e);
        }
    }
}