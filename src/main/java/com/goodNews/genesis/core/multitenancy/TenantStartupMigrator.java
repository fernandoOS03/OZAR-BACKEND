package com.goodNews.genesis.core.multitenancy;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Componente que ejecuta las migraciones de Flyway para todos los tenants
 * existentes (esquemas evt_*) al iniciar la aplicación Spring Boot.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "multitenancy.migrate-all-on-startup", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
public class TenantStartupMigrator {

    private final TenantMigrationService tenantMigrationService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("[TenantStartupMigrator] Verificando y migrando esquemas de tenants al iniciar la aplicación...");
        tenantMigrationService.migrateAllTenants();
    }
}
