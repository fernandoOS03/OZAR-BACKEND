package com.goodNews.genesis.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
public class TenantMigrationService {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Value("${multitenancy.tenant.migration-locations:classpath:db/migration/tenants}")
    private String tenantMigrationLocations;

    public TenantMigrationService(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    private final Set<String> initializedTenants = Collections.synchronizedSet(new HashSet<>());

    /**
     * Garantiza que el esquema del tenant esté creado y migrado con Flyway.
     * Si el esquema no ha sido migrado durante esta sesión, ejecuta initDatabaseForTenant.
     */
    public void ensureTenantMigrated(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            return;
        }

        if (!initializedTenants.contains(tenantId)) {
            synchronized (initializedTenants) {
                if (!initializedTenants.contains(tenantId)) {
                    initDatabaseForTenant(tenantId);
                    initializedTenants.add(tenantId);
                }
            }
        }
    }

    /**
     * Inicializa y ejecuta las migraciones de Flyway para un tenant/esquema específico.
     * 
     * Configura baselineVersion("0") para asegurar que las migraciones desde V1__init_tenant.sql
     * se ejecuten completas en esquemas recién creados o previamente baselineados.
     */
    public void initDatabaseForTenant(String tenantId) {
        log.info("[TenantMigration] Migrando esquema del tenant: '{}'", tenantId);
        jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS \"" + tenantId + "\"");

        asegurarEsquemaValido(tenantId);

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations(tenantMigrationLocations)
                .schemas(tenantId)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .createSchemas(true)
                .outOfOrder(true)
                .load();

        // repair() sincroniza los checksums en flyway_schema_history con los archivos actuales en disco.
        // Necesario tras consolidar V1→V19 en un solo script: el checksum de V1 cambia intencionalmente.
        flyway.repair();
        flyway.migrate();
        log.info("[TenantMigration] Esquema del tenant '{}' migrado exitosamente.", tenantId);
        initializedTenants.add(tenantId);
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
                    log.error("Error en Flyway para schema '{}': {}", schema, ex.getMessage(), ex);
                }
            }
        } catch (Exception e) {
            log.error("Error al intentar migrar schemas de tenants existentes: {}", e.getMessage(), e);
        }
    }
}
