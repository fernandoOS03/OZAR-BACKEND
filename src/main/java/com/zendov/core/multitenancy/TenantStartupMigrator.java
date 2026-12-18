package com.zendov.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * Componente que ejecuta las migraciones de Flyway para todos los tenants
 * activos
 * (esquemas evt_*) al iniciar la aplicación Spring Boot, utilizando un pool
 * acotado
 * de Virtual Threads de Java 21 y un Semaphore para no saturar las conexiones.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "multitenancy.migrate-all-on-startup", havingValue = "true", matchIfMissing = false)
public class TenantStartupMigrator {

    private final TenantMigrationService tenantMigrationService;
    private final JdbcTemplate jdbcTemplate;
    private final Semaphore migrationSemaphore;

    @Autowired
    public TenantStartupMigrator(TenantMigrationService tenantMigrationService,
            JdbcTemplate jdbcTemplate,
            @Value("${multitenancy.startup.max-concurrency:2}") int maxConcurrency) {
        this.tenantMigrationService = tenantMigrationService;
        this.jdbcTemplate = jdbcTemplate;
        this.migrationSemaphore = new Semaphore(maxConcurrency > 0 ? maxConcurrency : 2);
    }

    public TenantStartupMigrator(TenantMigrationService tenantMigrationService, JdbcTemplate jdbcTemplate) {
        this(tenantMigrationService, jdbcTemplate, 2);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info(
                "[TenantStartupMigrator] Verificando y migrando esquemas de tenants activos al iniciar la aplicación...");
        migrateActiveTenants();
    }

    public void migrateActiveTenants() {
        List<String> activeTenants;
        try {
            activeTenants = jdbcTemplate.queryForList(
                    "SELECT DISTINCT tenant_id FROM public.eventos WHERE activo = true AND tenant_id IS NOT NULL AND tenant_id != '' AND tenant_id != 'public'",
                    String.class);
        } catch (Exception e) {
            log.warn("[TenantStartupMigrator] No se pudieron consultar los eventos activos en public.eventos: {}",
                    e.getMessage());
            return;
        }

        if (activeTenants == null || activeTenants.isEmpty()) {
            log.info("[TenantStartupMigrator] No hay eventos activos para migrar al inicio.");
            return;
        }

        log.info(
                "[TenantStartupMigrator] Migrando {} eventos activos concurrentemente con Virtual Threads (máx 2 esquemas en paralelo)...",
                activeTenants.size());

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<Void>> futures = activeTenants.stream()
                    .map(tenantId -> CompletableFuture.runAsync(() -> {
                        try {
                            migrationSemaphore.acquire();
                            try {
                                tenantMigrationService.ensureTenantMigrated(tenantId);
                            } finally {
                                migrationSemaphore.release();
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            log.error("[TenantStartupMigrator] Migración interrumpida para tenant '{}': {}", tenantId,
                                    e.getMessage());
                        } catch (Exception e) {
                            log.error("[TenantStartupMigrator] Error migrando tenant activo '{}': {}", tenantId,
                                    e.getMessage(), e);
                        }
                    }, executor))
                    .toList();

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        }

        log.info("[TenantStartupMigrator] Finalizada la migración de eventos activos.");
    }
}
