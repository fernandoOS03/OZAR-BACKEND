package com.zendov.core.security.services;

import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.aspects.ModuleGuardAspect;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.shared.enums.ModuloEnum;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventModuleCapabilityServiceTest {

    @Mock
    private EventConfigurationRepository eventConfigurationRepository;

    private EventModuleCapabilityService capabilityService;
    private ModuleGuardAspect moduleGuardAspect;

    private static final String TENANT_ID = "evt_congreso_2026";
    private UUID eventoId;

    static class DummyService {
        @RequiresModule(ModuloEnum.PAGOS)
        public void executePaymentOperation() {
        }

        @RequiresModule(ModuloEnum.VIAJES)
        public void executeTravelOperation() {
        }
    }

    @BeforeEach
    void setUp() {
        capabilityService = new EventModuleCapabilityService(eventConfigurationRepository);
        moduleGuardAspect = new ModuleGuardAspect(capabilityService);

        eventoId = UUID.randomUUID();
        TenantContext.setCurrentTenant(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Caché en memoria: 50 llamadas consecutivas de ModuleGuardAspect invocan EventConfigurationRepository 1 vez, y tras evict() re-consultan")
    void testCacheAndEvictWithModuleGuardAspect() throws Exception {
        // Arrange
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT_ID);

        EventConfiguration config = EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .viajesActivo(false)
                .hotelesActivo(false)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .boletosActivo(false)
                .notificacionesActivo(false)
                .build();

        when(eventConfigurationRepository.findByEventoTenantId(TENANT_ID))
                .thenReturn(Optional.of(config));

        Method method = DummyService.class.getMethod("executePaymentOperation");
        MethodSignature methodSignature = mock(MethodSignature.class);
        when(methodSignature.getMethod()).thenReturn(method);

        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);

        // Act 1: 50 llamadas consecutivas a través del aspecto AOP
        for (int i = 0; i < 50; i++) {
            assertDoesNotThrow(() -> moduleGuardAspect.validateModuleAccess(joinPoint));
        }

        // Assert 1: EventConfigurationRepository debe haber sido llamado exactamente 1
        // vez
        verify(eventConfigurationRepository, times(1)).findByEventoTenantId(TENANT_ID);

        // Act 2: Invalidador explícito por ID de evento
        capabilityService.evict(eventoId);

        // Llamada 51 posterior a la invalidación
        assertDoesNotThrow(() -> moduleGuardAspect.validateModuleAccess(joinPoint));

        // Assert 2: Al invalidarse la caché, debe haber vuelto a consultar la base de
        // datos (total 2 veces)
        verify(eventConfigurationRepository, times(2)).findByEventoTenantId(TENANT_ID);
    }

    @Test
    @DisplayName("Módulo deshabilitado lanza ModuleDisabledException y respeta caché")
    void testDisabledModuleThrowsExceptionAndCaches() throws Exception {
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT_ID);

        EventConfiguration config = EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .viajesActivo(false) // Deshabilitado
                .build();

        when(eventConfigurationRepository.findByEventoTenantId(TENANT_ID))
                .thenReturn(Optional.of(config));

        Method method = DummyService.class.getMethod("executeTravelOperation");
        MethodSignature methodSignature = mock(MethodSignature.class);
        when(methodSignature.getMethod()).thenReturn(method);

        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);

        // Act: 10 llamadas bloqueadas
        for (int i = 0; i < 10; i++) {
            assertThrows(ModuleDisabledException.class, () -> moduleGuardAspect.validateModuleAccess(joinPoint));
        }

        // El repositorio se consulta 1 sola vez
        verify(eventConfigurationRepository, times(1)).findByEventoTenantId(TENANT_ID);
    }
}
