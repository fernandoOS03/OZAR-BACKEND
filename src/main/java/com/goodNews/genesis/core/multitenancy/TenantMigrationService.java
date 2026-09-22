package com.goodNews.genesis.core.multitenancy;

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

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();

    @Value("${multitenancy.tenant.migration-locations:classpath:db/migration/tenants}")
    private String tenantMigrationLocations;

    private String cachedScriptInicialContent;
    private Boolean cachedTieneIncrementales;

    public TenantMigrationService(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    private final Set<String> initializedTenants = Collections.synchronizedSet(new HashSet<>());

    @PostConstruct
    public void init() {
        try {
            this.cachedScriptInicialContent = cargarScriptInicial();
            this.cachedTieneIncrementales = verificarMigracionesIncrementales("1");
            log.info("[TenantMigration] Script inicial pre-cargado en memoria ({} bytes)",
                    cachedScriptInicialContent.length());
        } catch (Exception e) {
            log.warn("[TenantMigration] No se pudo pre-cargar el script inicial: {}", e.getMessage());
        }
    }

    /**
     * Garantiza que el esquema del tenant esté creado y migrado.
     * Si el esquema no ha sido migrado durante esta sesión, ejecuta initDatabaseForTenant.
     */
    public void ensureTenantMigrated(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }

        if (!initializedTenants.contains(tenantId)) {
            initDatabaseForTenant(tenantId);
        }
    }

    /**
     * Inicializa el esquema del tenant.
     *
     * <p><b>Fast-path (esquema nuevo):</b> Ejecuta directamente las sentencias DDL
     * pre-cargadas en memoria y la inserción del historial Flyway en una sola transacción JDBC.
     * Evita el arranque del framework Flyway y la lectura síncrona de disco en cada petición.</p>
     *
     * <p><b>Fallback (esquema existente):</b> Migración incremental estándar con Flyway.</p>
     */
    public void initDatabaseForTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }
        synchronized (initializedTenants) {
            if (initializedTenants.contains(tenantId)) {
                return;
            }
            long inicio = System.currentTimeMillis();
            if (!esTenantInicializado(tenantId)) {
                provisionarEsquemaNuevo(tenantId);
                
                boolean tieneIncrementales = (cachedTieneIncrementales != null) 
                        ? cachedTieneIncrementales 
                        : verificarMigracionesIncrementales("1");

                if (tieneIncrementales) {
                    crearFlyway(tenantId).migrate();
                }
                log.info("[TenantMigration] Fast-path: esquema '{}' creado y registrado en {} ms",
                        tenantId, System.currentTimeMillis() - inicio);
            } else {
                migrarEsquemaExistente(tenantId);
            }
            initializedTenants.add(tenantId);
        }
    }

    /**
     * Crea el esquema, ejecuta todas las DDLs e inserta la fila inicial en flyway_schema_history
     * en una sola llamada JDBC a la base de datos.
     */
    private void provisionarEsquemaNuevo(String tenantId) {
        String scriptContent = (cachedScriptInicialContent != null)
                ? cachedScriptInicialContent
                : cargarScriptInicial();

        String flywayHistorySql = "\nCREATE TABLE IF NOT EXISTS \"" + tenantId + "\".flyway_schema_history (\n"
                + "    installed_rank INT NOT NULL PRIMARY KEY,\n"
                + "    version VARCHAR(50),\n"
                + "    description VARCHAR(200) NOT NULL,\n"
                + "    type VARCHAR(20) NOT NULL,\n"
                + "    script VARCHAR(1000) NOT NULL,\n"
                + "    checksum INT,\n"
                + "    installed_by VARCHAR(100) NOT NULL,\n"
                + "    installed_on TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,\n"
                + "    execution_time INT NOT NULL,\n"
                + "    success BOOLEAN NOT NULL\n"
                + ");\n"
                + "INSERT INTO \"" + tenantId + "\".flyway_schema_history\n"
                + "(installed_rank, version, description, type, script, checksum, installed_by, execution_time, success)\n"
                + "VALUES (1, '1', 'init tenant', 'SQL', '" + SCRIPT_INICIAL + "', NULL, CURRENT_USER, 0, TRUE)\n"
                + "ON CONFLICT (installed_rank) DO NOTHING;\n";

        String sql = "CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\";\n"
                + "SET search_path TO \"" + tenantId + "\";\n"
                + scriptContent + "\n"
                + flywayHistorySql;

        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (Exception e) {
            log.error("[TenantMigration] Error al ejecutar el script inicial para el tenant '{}'", tenantId, e);
            throw new IllegalStateException(
                    "No se pudo ejecutar el script inicial del tenant '" + tenantId + "': " + e.getMessage(), e);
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
        flyway.repair();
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
     * Determina si el esquema ya fue inicializado (tiene flyway_schema_history o tablas).
     * Consulta la caché de catálogo (to_regclass), no information_schema, para ser rápido.
     */
    private boolean esTenantInicializado(String tenantId) {
        try {
            Boolean conHistorial = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.flyway_schema_history') IS NOT NULL",
                    Boolean.class, tenantId);
            Boolean conParticipantes = jdbcTemplate.queryForObject(
                    "SELECT to_regclass(quote_ident(?) || '.participantes') IS NOT NULL",
                    Boolean.class, tenantId);
            return Boolean.TRUE.equals(conHistorial) || Boolean.TRUE.equals(conParticipantes);
        } catch (Exception e) {
            log.warn("[TenantMigration] No se pudo verificar el estado del esquema '{}'. Se asume no inicializado: {}",
                    tenantId, e.getMessage());
            return false;
        }
    }

    private String cargarScriptInicial() {
        String ruta = rutaBase() + "/" + SCRIPT_INICIAL;
        try {
            Resource resource = resourceResolver.getResource(ruta);
            if (!resource.exists()) {
                throw new IllegalStateException("No se encontró el script consolidado: " + ruta);
            }
            try (InputStream input = resource.getInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el script consolidado " + ruta, e);
        }
    }

    /**
     * Indica si existen archivos de migración con versión superior a {@code versionBaseline},
     * que deberían aplicarse con Flyway estándar tras el baseline de un esquema nuevo.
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
     * Verifica si el esquema del tenant fue previamente baselineado de forma incompleta
     * (por ejemplo, registrando V1 en flyway_schema_history sin haber creado la tabla participantes).
     * Si detecta esta inconsistencia, limpia flyway_schema_history para forzar la migración desde V1.
     */
    private void asegurarEsquemaValido(String tenantId) {
        try {
            String checkTableSql = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = 'participantes'";
            Integer count = jdbcTemplate.queryForObject(checkTableSql, Integer.class, tenantId);

            if (count == null || count == 0) {
                String checkFlywaySql = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = 'flyway_schema_history'";
                Integer flywayCount = jdbcTemplate.queryForObject(checkFlywaySql, Integer.class, tenantId);

                if (flywayCount != null && flywayCount > 0) {
                    log.warn("[TenantMigration] El tenant '{}' tiene flyway_schema_history pero no contiene la tabla 'participantes'. Reseteando historia de Flyway...", tenantId);
                    jdbcTemplate.execute("DROP TABLE IF EXISTS \"" + tenantId + "\".flyway_schema_history CASCADE");
                }
            }
        } catch (Exception ex) {
            log.warn("[TenantMigration] No se pudo verificar la integridad del esquema '{}': {}", tenantId, ex.getMessage());
        }
    }

    public void migrateAllTenants() {
        try {
            Set<String> schemas = new HashSet<>(
                    jdbcTemplate.queryForList("SELECT nspname FROM pg_namespace WHERE nspname LIKE 'evt_%'", String.class)
            );

            try {
                List<String> eventTenants = jdbcTemplate.queryForList(
                        "SELECT DISTINCT tenant_id FROM public.eventos WHERE tenant_id IS NOT NULL AND tenant_id != '' AND tenant_id != 'public'",
                        String.class
                );
                schemas.addAll(eventTenants);
            } catch (Exception ex) {
                log.warn("No se pudieron leer tenant_id de la tabla eventos: {}", ex.getMessage());
            }

            for (String schema : schemas) {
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