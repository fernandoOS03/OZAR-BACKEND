package com.goodNews.genesis.core.multitenancy;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.List;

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

    public void initDatabaseForTenant(String tenantId) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations(tenantMigrationLocations)
                .schemas(tenantId)
                .baselineOnMigrate(true)
                .load();

        flyway.migrate();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void migrateAllTenants() {
        try {
            // Encontrar todos los schemas de tenants existentes
            List<String> schemas = jdbcTemplate.queryForList(
                    "SELECT nspname FROM pg_namespace WHERE nspname LIKE 'evt_%'", String.class);
            
            for (String schema : schemas) {
                try {
                    jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS " + schema + ".campos_formulario (" +
                            "id UUID PRIMARY KEY DEFAULT gen_random_uuid()," +
                            "llave VARCHAR(50) NOT NULL," +
                            "etiqueta VARCHAR(150) NOT NULL," +
                            "tipo VARCHAR(20) NOT NULL," +
                            "requerido BOOLEAN NOT NULL DEFAULT false," +
                            "opciones JSONB," +
                            "orden INT NOT NULL DEFAULT 0," +
                            "es_esencial BOOLEAN NOT NULL DEFAULT false," +
                            "reglas_validacion JSONB)");
                } catch (Exception ex) {
                    System.err.println("Error forzando tabla en schema " + schema + ": " + ex.getMessage());
                }
                
                try {
                    initDatabaseForTenant(schema);
                } catch (Exception ex) {
                    System.err.println("Error en Flyway para schema " + schema + ": " + ex.getMessage());
                }
            }
        } catch (Exception e) {
            // Si la db no está lista o falla la consulta inicial
            System.err.println("Error al intentar migrar schemas de tenants existentes: " + e.getMessage());
        }
    }
}
