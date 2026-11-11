package com.zendov.core.multitenancy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TenantRunnerGuardTest {

    private PlatformTransactionManager transactionManager;
    private TenantMigrationService tenantMigrationService;
    private TenantRunner tenantRunner;

    @BeforeEach
    void setUp() {
        transactionManager = mock(PlatformTransactionManager.class);
        tenantMigrationService = mock(TenantMigrationService.class);
        tenantRunner = new TenantRunner(transactionManager, tenantMigrationService);

        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    @DisplayName("C-05 Guard: Lanza IllegalStateException si hay transaccion activa en esquema public/diferente al intentar cambiar de tenant")
    void transaccionActivaEnOtroEsquema_lanzaIllegalStateException() {
        TenantContext.clear(); // o public
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                tenantRunner.runInTenantContext("evt_tenant_1", () -> "resultado"));

        assertTrue(ex.getMessage().contains("[TenantRunner] Transaccion activa detectada"),
                "El mensaje debe indicar deteccion de transaccion anidada entre esquemas");
        assertTrue(ex.getMessage().contains("evt_tenant_1"),
                "El mensaje debe mencionar el tenant de destino");
        verify(tenantMigrationService, never()).ensureTenantMigrated(any());
    }

    @Test
    @DisplayName("C-05 Guard: Si se mantiene en el mismo tenant, permite ejecucion anidada sin lanzar excepcion")
    void mismoTenantConTransaccionActiva_noLanzaExcepcion() {
        TenantContext.setCurrentTenant("evt_tenant_1");
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        String result = tenantRunner.runInTenantContext("evt_tenant_1", () -> "ok-mismo-tenant");

        assertEquals("ok-mismo-tenant", result);
        verify(tenantMigrationService, times(1)).ensureTenantMigrated("evt_tenant_1");
    }

    @Test
    @DisplayName("C-05 Guard: Sin transaccion activa, la ejecucion hacia un nuevo tenant procede normalmente")
    void sinTransaccionActiva_ejecutaConExito() {
        TenantContext.clear();
        TransactionSynchronizationManager.setActualTransactionActive(false);

        String result = tenantRunner.runInTenantContext("evt_tenant_2", () -> "exito-sin-tx-previa");

        assertEquals("exito-sin-tx-previa", result);
        verify(tenantMigrationService, times(1)).ensureTenantMigrated("evt_tenant_2");
    }

    @Test
    @DisplayName("C-05 Guard: Tenant public o default no se considera tenant aislado que requiera guard")
    void tenantDefaultOPublic_noLanzaExcepcion() {
        TenantContext.clear();
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        String result = tenantRunner.runInTenantContext("public", () -> "ok-public");

        assertEquals("ok-public", result);
        verify(tenantMigrationService, never()).ensureTenantMigrated("public");
    }
}
