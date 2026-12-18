package com.zendov.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.function.Supplier;

@Slf4j
@Component
public class TenantRunner {

    private final PlatformTransactionManager transactionManager;
    private final TenantMigrationService tenantMigrationService;

    public TenantRunner(PlatformTransactionManager transactionManager,
            @Lazy TenantMigrationService tenantMigrationService) {
        this.transactionManager = transactionManager;
        this.tenantMigrationService = tenantMigrationService;
    }

    public <T> T runInTenantContext(String tenantId, Supplier<T> action) {
        Objects.requireNonNull(action, "action no puede ser null");

        String tenantAnterior = TenantContext.getCurrentTenant();
        boolean mismoTenant = Objects.equals(tenantAnterior, tenantId);
        boolean transaccionActiva = TransactionSynchronizationManager.isActualTransactionActive();
        boolean esTenantAislado = tenantId != null && !tenantId.isBlank()
                && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId);
        boolean cambiandoDeEsquema = !mismoTenant && esTenantAislado;

        // Guard C-05: detecta transaccion externa en un esquema diferente que retendria
        // su conexion HikariCP mientras esta llamada abre una segunda (REQUIRES_NEW).
        // El orquestador debe estar libre de @Transactional antes de delegar al TenantRunner.
        if (cambiandoDeEsquema && transaccionActiva) {
            String tenantActual = tenantAnterior != null ? tenantAnterior : "(default/public)";
            throw new IllegalStateException(
                    "[TenantRunner] Transaccion activa detectada en esquema '" + tenantActual +
                    "' al intentar cambiar al esquema '" + tenantId + "'. " +
                    "El metodo orquestador no debe ser @Transactional: retendria una conexion HikariCP " +
                    "mientras REQUIRES_NEW toma otra, agotando el pool con concurrencia baja.");
        }

        if (esTenantAislado) {
            tenantMigrationService.ensureTenantMigrated(tenantId);
        }

        int propagation = cambiandoDeEsquema || !transaccionActiva
                ? TransactionDefinition.PROPAGATION_REQUIRES_NEW
                : TransactionDefinition.PROPAGATION_REQUIRED;

        try {
            TenantContext.setCurrentTenant(tenantId);

            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(propagation);

            return template.execute(status -> {
                try {
                    return action.get();
                } catch (RuntimeException e) {
                    status.setRollbackOnly();
                    log.error("[TenantRunner] Error de ejecucion en tenant context '{}': {}", tenantId, e.getMessage(),
                            e);
                    throw e;
                } catch (Exception e) {
                    status.setRollbackOnly();
                    log.error("[TenantRunner] Error no controlado en tenant context '{}': {}", tenantId, e.getMessage(),
                            e);
                    throw new IllegalStateException("Error en contexto del tenant: " + e.getMessage(), e);
                }
            });
        } finally {
            if (tenantAnterior != null) {
                TenantContext.setCurrentTenant(tenantAnterior);
            } else {
                TenantContext.clear();
            }
        }
    }

    /**
     * Variante Runnable para acciones que no retornan valor.
     */
    public void runInTenantContext(String tenantId, Runnable action) {
        runInTenantContext(tenantId, () -> {
            action.run();
            return null;
        });
    }

    public <T> T runInTenant(String tenantId, Supplier<T> action) {
        return runInTenantContext(tenantId, action);
    }

    public void runInTenant(String tenantId, Runnable action) {
        runInTenantContext(tenantId, action);
    }
}