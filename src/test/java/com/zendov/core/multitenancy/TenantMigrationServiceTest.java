package com.zendov.core.multitenancy;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantMigrationServiceTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private Connection connection;

    @Mock
    private PreparedStatement preparedStatement;

    private TenantMigrationService migrationService;

    @BeforeEach
    void setUp() {
        migrationService = new TenantMigrationService(dataSource, jdbcTemplate, false, false);
    }

    @Test
    @DisplayName("M-14: Configuración segura por defecto (baselineOnMigrate=false, outOfOrder=false)")
    void testFlywayDefaultConfigurationPropertiesAreSafe() {
        boolean baseline = (boolean) ReflectionTestUtils.getField(migrationService, "flywayBaselineOnMigrate");
        boolean outOfOrder = (boolean) ReflectionTestUtils.getField(migrationService, "flywayOutOfOrder");

        assertFalse(baseline, "baselineOnMigrate debe ser false por defecto en entornos productivos");
        assertFalse(outOfOrder, "outOfOrder debe ser false por defecto para evitar inconsistencias en producción");
    }

    @Test
    @DisplayName("M-14: Versión máxima no usa '21' fija y se calcula dinámicamente desde los scripts")
    void testCachedMaxVersionCalculatedDynamically() {
        String maxVersion = migrationService.getCachedMaxVersion();
        assertNotNull(maxVersion);
        assertNotEquals("21", maxVersion, "La versión máxima no debe estar fija en '21'");
        assertTrue(Integer.parseInt(maxVersion) >= 25, "La versión debe ser al menos 25 según los scripts V*.sql existentes");
    }

    @Test
    @DisplayName("M-14: FlywayValidateException lanza IllegalStateException alertando sin ejecutar repair automático")
    void testFlywayValidateExceptionThrowsIllegalStateExceptionWithoutRepair() throws Exception {
        String tenantId = "evt_corrupted_checksum";

        // Simular que el tenant ya está inicializado para que use migrarEsquemaExistente
        when(jdbcTemplate.queryForObject(contains(".participantes"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(true);

        when(jdbcTemplate.queryForObject(contains(".grupos"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(true);
        when(jdbcTemplate.queryForObject(contains(".hoteles"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(true);

        TenantMigrationService spyService = spy(migrationService);

        Flyway mockFlyway = mock(Flyway.class);
        FlywayValidateException validateException = mock(FlywayValidateException.class);
        when(validateException.getMessage()).thenReturn("Migration checksum mismatch for migration version 1");

        doThrow(validateException).when(mockFlyway).migrate();
        doReturn(mockFlyway).when(spyService).crearFlyway(tenantId);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            spyService.initDatabaseForTenant(tenantId);
        });

        assertNotNull(ex);
        assertTrue(ex.getMessage().contains("Migración inconsistente en " + tenantId),
                "El mensaje debe alertar sobre la migración inconsistente");
        // Verificar que repair() NUNCA se invoca automáticamente
        verify(mockFlyway, never()).repair();
    }

    @Test
    @DisplayName("M-14: Distributed Lock adquiere y libera pg_advisory_lock en la misma conexión")
    void testDistributedLockAcquiresAndReleasesOnSameConnection() throws Exception {
        String tenantId = "evt_distributed_test";

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(contains("pg_advisory_lock"))).thenReturn(preparedStatement);
        when(connection.prepareStatement(contains("pg_advisory_unlock"))).thenReturn(preparedStatement);

        java.lang.reflect.Method acquireMethod = TenantMigrationService.class.getDeclaredMethod("acquireDistributedLock", String.class);
        acquireMethod.setAccessible(true);

        AutoCloseable lockHandle = (AutoCloseable) acquireMethod.invoke(migrationService, tenantId);
        assertNotNull(lockHandle, "Debe devolver un handle AutoCloseable");

        // Verificar que se ejecutó SELECT pg_advisory_lock
        verify(connection).prepareStatement("SELECT pg_advisory_lock(hashtext(?)::bigint)");
        verify(preparedStatement).setString(1, "migrate:" + tenantId);
        verify(preparedStatement).execute();

        // Liberar el lock
        lockHandle.close();

        // Verificar que se ejecutó SELECT pg_advisory_unlock en la misma conexión
        verify(connection).prepareStatement("SELECT pg_advisory_unlock(hashtext(?)::bigint)");
        verify(preparedStatement, times(2)).setString(1, "migrate:" + tenantId);
        verify(preparedStatement, times(2)).execute();
        verify(connection).close();
    }

    @Test
    @DisplayName("M-14: Invalidación de caché (evictTenant y evictAll) limpia el estado de migratedTenants")
    void testTenantEvictionAndInvalidation() {
        String tenant1 = "evt_tenant_alpha";
        String tenant2 = "evt_tenant_beta";

        String maxVersion = migrationService.getCachedMaxVersion();

        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, String> map =
                (ConcurrentHashMap<String, String>) ReflectionTestUtils.getField(migrationService, "migratedTenants");
        assertNotNull(map);
        map.put(tenant1, maxVersion);
        map.put(tenant2, maxVersion);

        assertTrue(migrationService.isTenantMigrated(tenant1));
        assertTrue(migrationService.isTenantMigrated(tenant2));
        assertEquals(Set.of(tenant1, tenant2), migrationService.getMigratedTenants());

        // Evict tenant1
        migrationService.evictTenant(tenant1);
        assertFalse(migrationService.isTenantMigrated(tenant1));
        assertTrue(migrationService.isTenantMigrated(tenant2));

        // Evict all
        migrationService.evictAll();
        assertFalse(migrationService.isTenantMigrated(tenant2));
        assertTrue(migrationService.getMigratedTenants().isEmpty());
    }

    @Test
    @DisplayName("M-14: Invalida tenant si su versión migrada es menor a la versión disponible más reciente")
    void testTenantInvalidationWhenNewMigrationArrives() {
        String tenantId = "evt_outdated_tenant";

        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, String> map =
                (ConcurrentHashMap<String, String>) ReflectionTestUtils.getField(migrationService, "migratedTenants");
        assertNotNull(map);

        // Simulamos que el tenant fue migrado a una versión anterior (ej. 24)
        map.put(tenantId, "24");

        // Si la versión actual es >= 25, isTenantMigrated debe reportar false forzando re-chequeo
        assertFalse(migrationService.isTenantMigrated(tenantId),
                "Un tenant en versión 24 debe ser considerado no migrado cuando la versión más reciente es >= 25");
    }

    @Test
    @DisplayName("M-14: asegurarEsquemaValido no ejecuta provisionarEsquemaNuevo si faltan tablas en esquema parcial")
    void testAsegurarEsquemaValidoDoesNotRunFullProvisioningOnPartialSchema() throws Exception {
        String tenantId = "evt_partial_schema";

        // Simular esquema parcial: participantes existe (1/3), grupos y hoteles faltan
        when(jdbcTemplate.queryForObject(contains(".participantes"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(true);
        when(jdbcTemplate.queryForObject(contains(".grupos"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(false);
        when(jdbcTemplate.queryForObject(contains(".hoteles"), eq(Boolean.class), eq(tenantId)))
                .thenReturn(false);

        TenantMigrationService spyService = spy(migrationService);

        java.lang.reflect.Method method = TenantMigrationService.class.getDeclaredMethod("asegurarEsquemaValido", String.class);
        method.setAccessible(true);
        method.invoke(spyService, tenantId);

        // Verificar que NO se invoca provisionarEsquemaNuevo
        verify(spyService, never()).provisionarEsquemaNuevo(anyString());
    }

    @Test
    @DisplayName("M-14: TenantFilter delega evict y evictAll a TenantMigrationService")
    void testTenantFilterDelegatesEvictToTenantMigrationService() {
        TenantFilter tenantFilter = new TenantFilter(jdbcTemplate, migrationService, null, null);

        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, String> map =
                (ConcurrentHashMap<String, String>) ReflectionTestUtils.getField(migrationService, "migratedTenants");
        assertNotNull(map);

        String maxVersion = migrationService.getCachedMaxVersion();
        map.put("evt_test_1", maxVersion);
        map.put("evt_test_2", maxVersion);

        assertTrue(migrationService.isTenantMigrated("evt_test_1"));

        tenantFilter.evict("evt_test_1");
        assertFalse(migrationService.isTenantMigrated("evt_test_1"));
        assertTrue(migrationService.isTenantMigrated("evt_test_2"));

        tenantFilter.evictAll();
        assertFalse(migrationService.isTenantMigrated("evt_test_2"));
        assertTrue(migrationService.getMigratedTenants().isEmpty());
    }
}
