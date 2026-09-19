package com.goodNews.genesis.core.multitenancy;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Componente de infraestructura para ejecutar operaciones de negocio en el contexto
 * de un tenant específico dentro de una frontera de transacción independiente.
 *
 * <p>Fuerza a Spring/JPA a solicitar una nueva conexión JDBC para el tenant indicado,
 * activando la resolución nativa en {@link SchemaMultiTenantConnectionProvider}
 * sin necesidad de ejecutar sentencias SQL imperativas (como 'SET SCHEMA') en la capa de servicio.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TenantRunner {

    private final PlatformTransactionManager transactionManager;

    /**
     * Ejecuta una acción dentro del contexto transaccional del tenant especificado.
     *
     * @param tenantId   Identificador del esquema del tenant (ej: "evt_campamento")
     * @param action     Acción a ejecutar dentro del contexto del tenant
     * @param <T>        Tipo de retorno
     * @return Resultado de la ejecución
     */
    public <T> T runInTenantContext(String tenantId, Supplier<T> action) {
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
