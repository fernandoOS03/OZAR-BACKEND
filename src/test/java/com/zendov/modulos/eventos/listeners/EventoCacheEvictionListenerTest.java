package com.zendov.modulos.eventos.listeners;

import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.events.EventoActualizadoEvent;
import com.zendov.modulos.eventos.events.EventoEliminadoEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventoCacheEvictionListenerTest {

    @Mock
    private TenantMetadataCacheService tenantMetadataCacheService;

    @Mock
    private EventModuleCapabilityService eventModuleCapabilityService;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @Mock
    private TenantFilter tenantFilter;

    @InjectMocks
    private EventoCacheEvictionListener listener;

    @Test
    @DisplayName("onEventoActualizado desaloja las 4 cachés correspondientes")
    void testOnEventoActualizado() {
        UUID eventoId = UUID.randomUUID();
        String tenantId = "evt_tech_conf";

        listener.onEventoActualizado(new EventoActualizadoEvent(eventoId, tenantId));

        verify(tenantMetadataCacheService).evict(eventoId);
        verify(tenantMetadataCacheService).evictByTenant(tenantId);
        verify(eventModuleCapabilityService).evict(eventoId);
        verify(tenantOwnershipGuard).evict(eventoId);
        verify(tenantOwnershipGuard).evictByTenant(tenantId);
        verify(tenantFilter).evict(tenantId);
    }

    @Test
    @DisplayName("onEventoEliminado desaloja las 4 cachés correspondientes")
    void testOnEventoEliminado() {
        UUID eventoId = UUID.randomUUID();
        String tenantId = "evt_tech_conf";

        listener.onEventoEliminado(new EventoEliminadoEvent(eventoId, tenantId));

        verify(tenantMetadataCacheService).evict(eventoId);
        verify(tenantMetadataCacheService).evictByTenant(tenantId);
        verify(eventModuleCapabilityService).evict(eventoId);
        verify(tenantOwnershipGuard).evict(eventoId);
        verify(tenantOwnershipGuard).evictByTenant(tenantId);
        verify(tenantFilter).evict(tenantId);
    }

    @Test
    @DisplayName("Maneja eventoId nulo sin fallar")
    void testEventoIdNulo() {
        listener.onEventoActualizado(new EventoActualizadoEvent(null, "evt_test"));
        verifyNoInteractions(tenantMetadataCacheService, eventModuleCapabilityService, tenantOwnershipGuard, tenantFilter);
    }
}
