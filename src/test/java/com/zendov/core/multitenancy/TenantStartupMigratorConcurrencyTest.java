package com.zendov.core.multitenancy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantStartupMigratorConcurrencyTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Concurrencia: Múltiples hilos concurrentes llamando a ensureTenantMigrated para el mismo tenant ejecutan la migración exactamente 1 vez")
    void testConcurrentEnsureTenantMigratedExecutesOnce() throws Exception {
        TenantMigrationService migrationService = spy(new TenantMigrationService(dataSource, jdbcTemplate));
        AtomicInteger initCount = new AtomicInteger(0);

        doAnswer(invocation -> {
            initCount.incrementAndGet();
            // Simular tiempo de ejecución de scripts Flyway / DDL
            Thread.sleep(30);
            return null;
        }).when(migrationService).initDatabaseForTenant(anyString());

        int numThreads = 30;
        String tenantId = "evt_congreso_simultaneo";
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(numThreads);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < numThreads; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await(); // Todos los hilos arrancan simultáneamente
                        migrationService.ensureTenantMigrated(tenantId);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            // Disparar todos los hilos al mismo tiempo
            startLatch.countDown();
            boolean completed = doneLatch.await(10, TimeUnit.SECONDS);
            assertTrue(completed, "Todos los hilos virtuales debieron completar en menos de 10 segundos");
        }

        // Verificaciones
        assertEquals(1, initCount.get(),
                "initDatabaseForTenant debe ejecutarse exactamente 1 vez a pesar de 30 peticiones simultáneas");
        verify(migrationService, times(1)).initDatabaseForTenant(tenantId);
        assertTrue(migrationService.isTenantMigrated(tenantId),
                "El tenant debe registrarse en la caché migratedTenants");
        assertTrue(migrationService.getMigratedTenants().contains(tenantId));
    }

    @Test
    @DisplayName("TenantStartupMigrator: Migra eventos activos concurrentemente con Virtual Threads y Semaphore(4) sin duplicaciones")
    void testTenantStartupMigratorConcurrentActiveTenants() throws Exception {
        TenantMigrationService migrationService = spy(new TenantMigrationService(dataSource, jdbcTemplate));
        AtomicInteger activeMigrations = new AtomicInteger(0);
        AtomicInteger maxObservedConcurrency = new AtomicInteger(0);

        doAnswer(invocation -> {
            int current = activeMigrations.incrementAndGet();
            maxObservedConcurrency.accumulateAndGet(current, Math::max);
            Thread.sleep(40); // Simular DDL
            activeMigrations.decrementAndGet();
            return null;
        }).when(migrationService).initDatabaseForTenant(anyString());

        List<String> activeTenants = List.of(
                "evt_1", "evt_2", "evt_3", "evt_4", "evt_5",
                "evt_6", "evt_7", "evt_8", "evt_9", "evt_10");

        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenReturn(activeTenants);

        TenantStartupMigrator migrator = new TenantStartupMigrator(migrationService, jdbcTemplate, 4);

        // Ejecutar migración al inicio
        migrator.migrateActiveTenants();

        // Verificar que ningún hilo excedió la concurrencia máxima del Semaphore(4)
        assertTrue(maxObservedConcurrency.get() <= 4,
                "La concurrencia máxima (" + maxObservedConcurrency.get()
                        + ") no debe exceder los 4 permisos del semáforo");

        // Todos los tenants deben estar migrados
        for (String tenant : activeTenants) {
            assertTrue(migrationService.isTenantMigrated(tenant), "Tenant " + tenant + " debe estar migrado");
            verify(migrationService, times(1)).ensureTenantMigrated(tenant);
        }

        // Si se ejecuta una segunda pasada (o peticiones lazy simultáneas), no deben
        // duplicarse migraciones
        migrator.migrateActiveTenants();
        for (String tenant : activeTenants) {
            verify(migrationService, times(1)).initDatabaseForTenant(tenant);
        }
    }
}
