package com.zendov.core.multitenancy;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.shared.enums.ModuloEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TenantMetadataCacheServiceTest {

    private JdbcTemplate jdbcTemplate;
    private CaffeineCacheManager cacheManager;
    private TenantMetadataCacheService service;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        cacheManager = new CaffeineCacheManager(CacheConfig.TENANT_METADATA_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder().maximumSize(100).expireAfterWrite(5, TimeUnit.MINUTES));
        service = new TenantMetadataCacheService(jdbcTemplate, cacheManager);
    }

    @Test
    @DisplayName("getTenantMetadata devuelve metadata y la cachea correctamente")
    @SuppressWarnings("unchecked")
    void testGetTenantMetadata_SuccessAndCache() {
        UUID eventoId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                eventoId, "evt_test", "test-slug", ownerId, true,
                Set.of(ModuloEnum.PAGOS, ModuloEnum.GRUPOS, ModuloEnum.HOSPEDAJE)
        );

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                .thenReturn(dummy);

        Optional<TenantMetadataCacheService.TenantMetadata> metaOpt = service.getTenantMetadata("evt_test");
        assertTrue(metaOpt.isPresent());
        TenantMetadataCacheService.TenantMetadata meta = metaOpt.get();
        assertEquals("evt_test", meta.schemaName());
        assertEquals("evt_test", meta.tenantId());
        assertEquals("test-slug", meta.slug());
        assertEquals(eventoId, meta.eventoId());
        assertEquals(ownerId, meta.organizadorId());
        assertEquals(ownerId, meta.ownerId());
        assertTrue(meta.activo());
        assertTrue(meta.pagosActivo());
        assertTrue(meta.gruposActivo());
        assertTrue(meta.hotelesActivo());
        assertFalse(meta.viajesActivo());
        assertFalse(meta.boletosActivo());
        assertFalse(meta.fotochecksActivo());
        assertFalse(meta.notificacionesActivo());
        assertTrue(meta.isModuleEnabled(ModuloEnum.PAGOS));
        assertTrue(meta.isModuleEnabled("PAGOS"));
        assertFalse(meta.isModuleEnabled(ModuloEnum.VIAJES));

        // Verificar que ambas claves (UUID, schemaName) y slug queden inscritas en cacheManager
        assertNotNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get("evt_test"));
        assertNotNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get(eventoId.toString()));
        assertNotNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get("test-slug"));

        // Invocación a evictByTenant limpia todas las claves vinculadas del cache
        service.evictByTenant("evt_test");
        assertNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get("evt_test"));
        assertNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get(eventoId.toString()));
        assertNull(cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE).get("test-slug"));
    }

    @Test
    @DisplayName("isModuleEnabled maneja alias CORREOS y NOTIFICACIONES correctamente")
    void testModuloCorreosNotificacionesAlias() {
        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                UUID.randomUUID(), "evt_test", "test-slug", UUID.randomUUID(), true,
                Set.of(ModuloEnum.NOTIFICACIONES)
        );

        assertTrue(dummy.isModuleEnabled(ModuloEnum.NOTIFICACIONES));
        assertTrue(dummy.isModuleEnabled(ModuloEnum.CORREOS));
        assertFalse(dummy.isModuleEnabled(ModuloEnum.BOLETOS));
    }
}
