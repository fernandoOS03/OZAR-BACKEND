package com.goodNews.genesis.core.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

@Slf4j
@Component
public class TenantRunner {

    private final PlatformTransactionManager transactionManager;
    private final TenantMigrationService tenantMigrationService;

    public TenantRunner(PlatformTransactionManager transactionManager, @Lazy TenantMigrationService tenantMigrationService) {
        this.transactionManager = transactionManager;
        this.tenantMigrationService = tenantMigrationService;
    }

    public <T> T runInTenantContext(String tenantId, Supplier<T> action) {
        if (tenantId != null && !tenantId.isBlank() && !TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            tenantMigrationService.ensureTenantMigrated(tenantId);
        }

        String tenantAnterior = TenantContext.getCurrentTenant();
        try {
            TenantContext.setCurrentTenant(tenantId);

            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            return template.execute(status -> {
                try {
                    return action.get();
                } catch (Exception e) {
                    status.setRollbackOnly();
                    log.warn("[TenantRunner] Error ejecutando acción en tenant {}: {}", tenantId, e.getMessage());
                    return null;
                }
            });
        } catch (org.springframework.transaction.UnexpectedRollbackException ex) {
            log.warn("[TenantRunner] Transacción revertida en tenant {}: {}", tenantId, ex.getMessage());
            return null;
        } catch (Exception ex) {
            log.error("[TenantRunner] Error inesperado en tenant context {}: {}", tenantId, ex.getMessage(), ex);
            return null;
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
}
