package com.zendov.modulos.eventos.listeners;

import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.events.EventoActualizadoEvent;
import com.zendov.modulos.eventos.events.EventoEliminadoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Listener de dominio que centraliza la invalidación de cachés asociadas al ciclo de vida del evento (M-24).
 * Se ejecuta AFTER_COMMIT para no invalidar prematuramente si la transacción hace rollback.
 * Con fallbackExecution = true se garantiza la ejecución incluso si la operación corre fuera de una transacción.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventoCacheEvictionListener {

    private final TenantMetadataCacheService tenantMetadataCacheService;
    private final EventModuleCapabilityService eventModuleCapabilityService;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final TenantFilter tenantFilter;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEventoActualizado(EventoActualizadoEvent event) {
        log.debug("Invalidando cachés por EventoActualizadoEvent: {}", event.eventoId());
        evictAll(event.eventoId(), event.tenantId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEventoEliminado(EventoEliminadoEvent event) {
        log.debug("Invalidando cachés por EventoEliminadoEvent: {}", event.eventoId());
        evictAll(event.eventoId(), event.tenantId());
    }

    private void evictAll(UUID eventoId, String tenantId) {
        if (eventoId == null) {
            return;
        }

        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evict(eventoId);
            if (tenantId != null && !tenantId.isBlank()) {
                tenantMetadataCacheService.evictByTenant(tenantId);
            }
        }

        if (eventModuleCapabilityService != null) {
            eventModuleCapabilityService.evict(eventoId);
        }

        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.evict(eventoId);
            if (tenantId != null && !tenantId.isBlank()) {
                tenantOwnershipGuard.evictByTenant(tenantId);
            }
        }

        if (tenantFilter != null && tenantId != null && !tenantId.isBlank()) {
            tenantFilter.evict(tenantId);
        }
    }
}
