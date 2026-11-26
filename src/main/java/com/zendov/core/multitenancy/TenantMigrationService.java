package com.zendov.core.multitenancy;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TenantMigrationService {

    private static final Pattern PATTERN_VERSION = Pattern.compile("^V(\\d+(?:[_.]\\d+)*)__.*\\.sql$");
    private static final Pattern VALID_TENANT_ID = Pattern.compile("^[a-z][a-z0-9_]{0,62}$");

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();

    @Value("${multitenancy.tenant.migration-locations:classpath:db/migration/tenants}")
    private String tenantMigrationLocations = "classpath:db/migration/tenants";

    @Value("${multitenancy.tenant.flyway.baseline-on-migrate:${spring.flyway.baseline-on-migrate:false}}")
    private boolean flywayBaselineOnMigrate = false;

    @Value("${multitenancy.tenant.flyway.out-of-order:${spring.flyway.out-of-order:false}}")
    private boolean flywayOutOfOrder = false;

    private static record MigrationInfo(int rank, String version, String description, String scriptName,
            String content, int checksum) {
    }

    private static final Pattern PATTERN_VERSION_DESC = Pattern.compile("^V(\\d+(?:[_.]\\d+)*)__(.*)\\.sql$");

    private final ConcurrentHashMap<String, ReentrantLock> tenantLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> migratedTenants = new ConcurrentHashMap<>();

    private List<MigrationInfo> cachedMigrations = new java.util.ArrayList<>();
    private String cachedConsolidatedSql;
    private String cachedFlywayHistoryTemplate;
    private volatile String cachedMaxVersion = "0";

    @Autowired
    public TenantMigrationService(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this(dataSource, jdbcTemplate, false, false);
    }

    public TenantMigrationService(DataSource dataSource, JdbcTemplate jdbcTemplate,
            boolean flywayBaselineOnMigrate, boolean flywayOutOfOrder) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
        this.flywayBaselineOnMigrate = flywayBaselineOnMigrate;
        this.flywayOutOfOrder = flywayOutOfOrder;
    }

    public TenantMigrationService() {
        this(null, null);
    }

    @PostConstruct
    public void init() {
        try {
            cargarTodasLasMigraciones();
            log.info(
                    "[TenantMigration] {} migraciones consolidadas pre-cargadas (versión máx: {}, script total: {} bytes)",
                    cachedMigrations.size(), cachedMaxVersion,
                    cachedConsolidatedSql != null ? cachedConsolidatedSql.length() : 0);
        } catch (Exception e) {
            log.warn("[TenantMigration] No se pudieron pre-cargar las migraciones: {}", e.getMessage(), e);
        }
    }

    public Set<String> getMigratedTenants() {
        return Collections.unmodifiableSet(migratedTenants.keySet());
    }

    public boolean isTenantMigrated(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return false;
        }
        String migratedVer = migratedTenants.get(tenantId);
        if (migratedVer == null) {
            return false;
        }
        String targetVer = getCachedMaxVersion();
        if ("0".equals(targetVer)) {
            return true;
        }
        return migratedVer.equals(targetVer);
    }

    public void evictTenant(String tenantId) {
        if (tenantId != null && !tenantId.isBlank()) {
            migratedTenants.remove(tenantId.trim());
        }
    }

    public void marcarTenantMigrado(String tenantId) {
        if (tenantId != null && !tenantId.isBlank() && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            migratedTenants.put(tenantId.trim(), getCachedMaxVersion());
        }
    }

    public void evictAll() {
        migratedTenants.clear();
    }

    public String getCachedMaxVersion() {
        if (cachedMaxVersion == null || "0".equals(cachedMaxVersion)) {
            cargarTodasLasMigraciones();
        }
        return cachedMaxVersion != null ? cachedMaxVersion : "0";
    }

    /**
     * Adquiere un lock distribuido a nivel de sesión en PostgreSQL (pg_advisory_lock).
     * Devuelve un AutoCloseable que garantiza la liberación en la misma conexión física.
     */
    private AutoCloseable acquireDistributedLock(String tenantId) {
        Connection conn = null;
        try {
            conn = dataSource.getConnection();
            if (conn == null) {
                return () -> {};
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT pg_advisory_lock(hashtext(?)::bigint)")) {
                ps.setString(1, "migrate:" + tenantId);
                ps.execute();
            }
            final Connection lockConnection = conn;
            return () -> {
                try {
                    try (PreparedStatement ps = lockConnection.prepareStatement("SELECT pg_advisory_unlock(hashtext(?)::bigint)")) {
                        ps.setString(1, "migrate:" + tenantId);
                        ps.execute();
                    }
                } catch (Exception e) {
                    log.warn("[TenantMigration] Error al liberar pg_advisory_lock para '{}': {}", tenantId, e.getMessage());
                } finally {
                    try {
                        lockConnection.close();
                    } catch (Exception e) {
                        log.warn("[TenantMigration] Error al cerrar conexión de advisory lock para '{}': {}", tenantId, e.getMessage());
                    }
                }
            };
        } catch (Exception e) {
            if (conn != null) {
                try {
                    conn.close();
                } catch (Exception closeEx) {
                    e.addSuppressed(closeEx);
                }
            }
            log.warn("[TenantMigration] No se pudo obtener pg_advisory_lock para '{}' (continuando con lock local): {}",
                    tenantId, e.getMessage());
            return () -> {};
        }
    }

    /**
     * Garantiza que el esquema del tenant esté creado y migrado de forma thread-safe
     * y cluster-safe utilizando sincronización local (ReentrantLock) y lock distribuido
     * en PostgreSQL (pg_advisory_lock) con single-flight lazy migration (double-checked locking).
     */
    public void ensureTenantMigrated(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }

        // Fast-check en memoria O(1)
        if (isTenantMigrated(tenantId)) {
            return;
        }

        if (!VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }

        // Comprobación ultraligera en BD antes del lock y antes de invocar a Flyway
        if (esUltimaVersionMigrada(tenantId)) {
            migratedTenants.put(tenantId, getCachedMaxVersion());
            log.debug("[TenantMigration] Fast-check: esquema '{}' ya se encuentra migrado en la versión '{}'.",
                    tenantId, getCachedMaxVersion());
            return;
        }

        ReentrantLock lock = tenantLocks.computeIfAbsent(tenantId, k -> new ReentrantLock());
        lock.lock();
        try {
            try (AutoCloseable distLock = acquireDistributedLock(tenantId)) {
                if (!isTenantMigrated(tenantId)) {
                    if (esUltimaVersionMigrada(tenantId)) {
                        migratedTenants.put(tenantId, getCachedMaxVersion());
                        log.debug("[TenantMigration] Fast-check: esquema '{}' ya se encuentra en la última versión.", tenantId);
                        return;
                    }
                    initDatabaseForTenant(tenantId);
                    migratedTenants.put(tenantId, getCachedMaxVersion());
                }
            } catch (RuntimeException re) {
                throw re;
            } catch (Exception ex) {
                throw new IllegalStateException("Error durante la migración del tenant '" + tenantId + "': " + ex.getMessage(), ex);
            }
        } finally {
            lock.unlock();
        }
    }

    private boolean esUltimaVersionMigrada(String tenantId) {
        String targetVersion = getCachedMaxVersion();
        if (targetVersion == null || "0".equals(targetVersion)) {
            return false;
        }
        String sql = String.format("SELECT success FROM \"%s\".flyway_schema_history WHERE version = ? LIMIT 1", tenantId);
        try {
            Boolean success = jdbcTemplate.queryForObject(sql, Boolean.class, targetVersion);
            return Boolean.TRUE.equals(success);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Inicializa el esquema del tenant.
     *
     * <p>
     * <b>Fast-path (esquema nuevo):</b> Ejecuta directamente en 1 sola llamada JDBC
     * (CREATE SCHEMA, SET LOCAL search_path, DDLs consolidadas y flyway_schema_history).
     * </p>
     *
     * <p>
     * <b>Fallback (esquema existente):</b> Migración incremental estándar con Flyway.
     * </p>
     */
    public void initDatabaseForTenant(String tenantId) {
        ejecutarMigracion(tenantId);
    }

    /**
     * Elimina un esquema de tenant recién provisionado durante la compensación
     * de un fallo en la creación atómica de un evento.
     */
    public void eliminarEsquemaTenant(String tenantId) {
        if (tenantId == null || !tenantId.startsWith("evt_") || !VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido para eliminación de esquema: " + tenantId);
        }

        String dropSql = "DROP SCHEMA IF EXISTS \"" + tenantId + "\" CASCADE";
        if (jdbcTemplate != null) {
            jdbcTemplate.execute(dropSql);
        } else if (dataSource != null) {
            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute(dropSql);
            } catch (Exception e) {
                throw new IllegalStateException("No se pudo eliminar el esquema del tenant '" + tenantId + "': " + e.getMessage(), e);
            }
        }
        evictTenant(tenantId);
        log.info("[TenantMigration] Esquema '{}' eliminado tras rollback de creación", tenantId);
    }

    private void ejecutarMigracion(String tenantId) {
        long inicio = System.currentTimeMillis();
        if (!esTenantInicializado(tenantId)) {
            provisionarEsquemaNuevo(tenantId);
            log.info("[TenantMigration] Fast-path: esquema '{}' creado y registrado en {} ms (1 solo roundtrip JDBC)",
                    tenantId, System.currentTimeMillis() - inicio);
        } else {
            migrarEsquemaExistente(tenantId);
        }
        migratedTenants.put(tenantId, getCachedMaxVersion());
    }

    /**
     * Crea el esquema, ejecuta todas las DDLs e inserta la totalidad de migraciones
     * en flyway_schema_history en 1 sola llamada JDBC a la base de datos (1 solo round-trip de red).
     */
    public void provisionarEsquemaNuevo(String tenantId) {
        if (!VALID_TENANT_ID.matcher(tenantId).matches()) {
            throw new IllegalArgumentException("Identificador de tenant inválido: " + tenantId);
        }

        if (cachedConsolidatedSql == null || cachedFlywayHistoryTemplate == null) {
            cargarTodasLasMigraciones();
        }

        String sql = "CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\";\n"
                + "SET LOCAL search_path TO \"" + tenantId + "\", public;\n"
                + cachedConsolidatedSql + "\n"
                + cachedFlywayHistoryTemplate.replace("{SCHEMA}", "\"" + tenantId + "\"")
                + "\nSET LOCAL search_path TO public;\n";

        try {
            if (jdbcTemplate != null) {
                jdbcTemplate.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
                    try (Statement statement = connection.createStatement()) {
                        statement.execute(sql);
                    }
                    return null;
                });
            } else {
                try (Connection connection = dataSource.getConnection();
                        Statement statement = connection.createStatement()) {
                    statement.execute(sql);
                }
            }
            log.debug("[TenantMigration] Script consolidado ejecutado en 1 solo viaje JDBC para schema '{}'", tenantId);
        } catch (Exception e) {
            log.error("[TenantMigration] Error al ejecutar el script consolidado para el tenant '{}': {}",
                    tenantId, e.getMessage(), e);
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
        try {
            flyway.migrate();
        } catch (org.flywaydb.core.api.exception.FlywayValidateException e) {
            log.error("[TenantMigration] Checksum inválido o inconsistencia detectada en migración del tenant '{}': requiere revisión manual",
                    tenantId, e);
            throw new IllegalStateException("Migración inconsistente en " + tenantId + ": " + e.getMessage(), e);
        }
        log.info("[TenantMigration] Esquema del tenant '{}' migrado exitosamente.", tenantId);
    }

    Flyway crearFlyway(String tenantId) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(tenantMigrationLocations)
                .schemas(tenantId)
                .baselineOnMigrate(flywayBaselineOnMigrate)
                .baselineVersion("0")
                .createSchemas(true)
                .outOfOrder(flywayOutOfOrder)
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
            return Boolean.TRUE.equals(conParticipantes);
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
                int checksum = calcularChecksum(sqlContent);
                migraciones.add(new MigrationInfo(rank++, version, desc, filename, sqlContent, checksum));
                sbSql.append("\n-- >>> INICIO ").append(filename).append(" <<<\n")
                        .append(sqlContent)
                        .append("\n-- >>> FIN ").append(filename).append(" <<<\n");
                if (compararVersiones(version, maxVer) > 0) {
                    maxVer = version;
                }
            }

            this.cachedMigrations = migraciones;
            this.cachedConsolidatedSql = sbSql.toString();
            this.cachedFlywayHistoryTemplate = generarFlywayHistoryTemplate(migraciones);
            this.cachedMaxVersion = maxVer;
        } catch (IOException e) {
            log.error("[TenantMigration] Error al cargar migraciones de tenant: {}", e.getMessage(), e);
            throw new IllegalStateException("Error al cargar migraciones de tenant", e);
        }
    }

    private static int calcularChecksum(String content) {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        for (String line : content.split("\\r?\\n")) {
            crc.update(line.getBytes(StandardCharsets.UTF_8));
        }
        return (int) crc.getValue();
    }

    private String generarFlywayHistoryTemplate(List<MigrationInfo> migraciones) {
        StringBuilder sb = new StringBuilder();
        sb.append("\nCREATE TABLE IF NOT EXISTS {SCHEMA}.flyway_schema_history (\n")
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

        if (!migraciones.isEmpty()) {
            sb.append("INSERT INTO {SCHEMA}.flyway_schema_history\n")
                    .append("(installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)\n")
                    .append("VALUES\n");
            for (int i = 0; i < migraciones.size(); i++) {
                MigrationInfo m = migraciones.get(i);
                if (i > 0)
                    sb.append(",\n");
                sb.append("(")
                        .append(m.rank()).append(", ")
                        .append("'").append(m.version()).append("', ")
                        .append("'").append(m.description().replace("'", "''")).append("', ")
                        .append("'SQL', ")
                        .append("'").append(m.scriptName().replace("'", "''")).append("', ")
                        .append(m.checksum()).append(", CURRENT_USER, 1, TRUE)");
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

    private String rutaBase() {
        String location = tenantMigrationLocations != null ? tenantMigrationLocations : "classpath:db/migration/tenants";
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
     * Verifica la integridad de las tablas principales del tenant (participantes, grupos, hoteles).
     * Si detecta tablas faltantes en un esquema existente, emite una alerta diagnóstica
     * sin ejecutar el script consolidado DDL para no provocar colisiones ni duplicar índices.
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
                        "[TenantMigration] El tenant '{}' no contiene todas las tablas principales (encontradas: {}/3). "
                                + "Esquema parcial detectado; Flyway procederá con migración incremental.",
                        tenantId, count);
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
