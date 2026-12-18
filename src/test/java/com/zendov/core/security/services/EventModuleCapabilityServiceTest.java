package com.zendov.core.security.services;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.core.security.annotations.RequiresModule;
import com.zendov.core.security.aspects.ModuleGuardAspect;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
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
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EventModuleCapabilityServiceTest {

    @Mock
    private EventConfigurationRepository eventConfigurationRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    private CaffeineCacheManager cacheManager;
    private TenantMetadataCacheService tenantMetadataCacheService;
    private EventModuleCapabilityService capabilityService;
    private ModuleGuardAspect moduleGuardAspect;

    private static final String TENANT_ID = "evt_congreso_2026";
    private UUID eventoId;
    private UUID ownerId;

    static class DummyService {
        @RequiresModule(ModuloEnum.PAGOS)
        public void executePaymentOperation() {
        }

        @RequiresModule(ModuloEnum.VIAJES)
        public void executeTravelOperation() {
        }

        @RequiresModule(ModuloEnum.CHECKIN)
        public void executeCheckinWithPathVar(@org.springframework.web.bind.annotation.PathVariable("eventoId") UUID eventoId) {
        }
    }

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        ownerId = UUID.randomUUID();

        cacheManager = new CaffeineCacheManager(CacheConfig.TENANT_METADATA_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder().maximumSize(100).expireAfterWrite(5, TimeUnit.MINUTES));
        tenantMetadataCacheService = new TenantMetadataCacheService(jdbcTemplate, cacheManager);

        capabilityService = new EventModuleCapabilityService(eventConfigurationRepository, eventoRepository, tenantMetadataCacheService);
        moduleGuardAspect = new ModuleGuardAspect(tenantMetadataCacheService, capabilityService);

        TenantContext.setCurrentTenant(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("SSoT con Caffeine: 50 llamadas consecutivas de ModuleGuardAspect consultan BD 1 sola vez y tras evict() re-consultan")
    @SuppressWarnings("unchecked")
    void testCacheAndEvictWithModuleGuardAspect() throws Exception {
        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true,
                Set.of(ModuloEnum.PAGOS)
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any()))
                .thenReturn(dummy);

        Method method = DummyService.class.getMethod("executePaymentOperation");
        MethodSignature methodSignature = mock(MethodSignature.class);
        when(methodSignature.getMethod()).thenReturn(method);

        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);

        // Act 1: 50 llamadas consecutivas a través del aspecto AOP
        for (int i = 0; i < 50; i++) {
            assertDoesNotThrow(() -> moduleGuardAspect.validateModuleAccess(joinPoint));
        }

        // Assert 1: BD consultada exactamente 1 vez por TenantMetadataCacheService
        verify(jdbcTemplate, times(1)).queryForObject(anyString(), any(RowMapper.class), any());

        // Act 2: Invalidador explícito por ID de evento delegando en tenantMetadataCacheService
        capabilityService.evict(eventoId);

        // Llamada 51 posterior a la invalidación
        assertDoesNotThrow(() -> moduleGuardAspect.validateModuleAccess(joinPoint));

        // Assert 2: Al invalidarse la caché, consulta nuevamente (total 2 veces)
        verify(jdbcTemplate, times(2)).queryForObject(anyString(), any(RowMapper.class), any());
    }

    @Test
    @DisplayName("Módulo deshabilitado lanza ModuleDisabledException y respeta caché de SSoT")
    @SuppressWarnings("unchecked")
    void testDisabledModuleThrowsExceptionAndCaches() throws Exception {
        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true,
                Set.of(ModuloEnum.PAGOS) // VIAJES está inactivo
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any()))
                .thenReturn(dummy);

        Method method = DummyService.class.getMethod("executeTravelOperation");
        MethodSignature methodSignature = mock(MethodSignature.class);
        when(methodSignature.getMethod()).thenReturn(method);

        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);

        // Act: 10 llamadas bloqueadas
        for (int i = 0; i < 10; i++) {
            assertThrows(ModuleDisabledException.class, () -> moduleGuardAspect.validateModuleAccess(joinPoint));
        }

        // BD consultada 1 sola vez gracias a SSoT Caffeine
        verify(jdbcTemplate, times(1)).queryForObject(anyString(), any(RowMapper.class), any());
    }

    @Test
    @DisplayName("Fallback limpio cuando TenantMetadataCacheService es nulo (en tests sin Spring context)")
    void testFallbackWhenTenantMetadataCacheServiceIsNull() {
        EventModuleCapabilityService standaloneService = new EventModuleCapabilityService(
                eventConfigurationRepository, eventoRepository, null);

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT_ID);

        EventConfiguration config = EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .viajesActivo(false)
                .hotelesActivo(true)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .boletosActivo(true)
                .notificacionesActivo(true)
                .checkinActivo(false)
                .build();

        when(eventConfigurationRepository.findByEventoTenantId(TENANT_ID)).thenReturn(Optional.of(config));
        when(eventConfigurationRepository.findByEventoId(eventoId)).thenReturn(Optional.of(config));

        assertTrue(standaloneService.isModuleEnabledForTenant(TENANT_ID, ModuloEnum.PAGOS));
        assertFalse(standaloneService.isModuleEnabledForTenant(TENANT_ID, ModuloEnum.VIAJES));
        assertTrue(standaloneService.isModuleEnabledForTenant(TENANT_ID, ModuloEnum.HOSPEDAJE));
        assertTrue(standaloneService.isModuleEnabledForTenant(TENANT_ID, ModuloEnum.CORREOS));
        assertFalse(standaloneService.isModuleEnabledForTenant(TENANT_ID, ModuloEnum.CHECKIN));

        assertTrue(standaloneService.isModuleEnabled(eventoId, ModuloEnum.BOLETOS));
        assertFalse(standaloneService.isModuleEnabled(eventoId, ModuloEnum.GRUPOS));
        assertFalse(standaloneService.isModuleEnabled(eventoId, ModuloEnum.CHECKIN));
    }

    @Test
    @DisplayName("ModuleGuardAspect resuelve eventoId de @PathVariable cuando TenantContext es public")
    @SuppressWarnings("unchecked")
    void testModuleGuardAspectResolvesPathVariableWhenTenantIsPublic() throws Exception {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        TenantMetadataCacheService.TenantMetadata disabledMeta = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true,
                Set.of(ModuloEnum.PAGOS)
        );
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(eventoId)))
                .thenReturn(disabledMeta);

        Method method = DummyService.class.getMethod("executeCheckinWithPathVar", UUID.class);
        MethodSignature methodSignature = mock(MethodSignature.class);
        when(methodSignature.getMethod()).thenReturn(method);

        JoinPoint joinPoint = mock(JoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(methodSignature);
        when(joinPoint.getArgs()).thenReturn(new Object[]{eventoId});

        assertThrows(ModuleDisabledException.class, () -> moduleGuardAspect.validateModuleAccess(joinPoint));

        capabilityService.evict(eventoId);
        TenantMetadataCacheService.TenantMetadata enabledMeta = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true,
                Set.of(ModuloEnum.CHECKIN)
        );
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), eq(eventoId)))
                .thenReturn(enabledMeta);

        assertDoesNotThrow(() -> moduleGuardAspect.validateModuleAccess(joinPoint));
    }

    @Test
    @DisplayName("Delegación de evict, evictByTenant y evictAll a TenantMetadataCacheService")
    void testEvictDelegation() {
        TenantMetadataCacheService mockCacheService = mock(TenantMetadataCacheService.class);
        EventModuleCapabilityService service = new EventModuleCapabilityService(mockCacheService);

        service.evict(eventoId);
        verify(mockCacheService, times(1)).evict(eventoId);

        service.evictByTenant(TENANT_ID);
        verify(mockCacheService, times(1)).evictByTenant(TENANT_ID);

        service.evictAll();
        verify(mockCacheService, times(1)).evictAll();
    }
}
