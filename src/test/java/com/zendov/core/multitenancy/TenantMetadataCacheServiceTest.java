package com.zendov.core.multitenancy;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.shared.enums.ModuloEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.dao.EmptyResultDataAccessException;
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

        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any()))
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
        assertFalse(meta.checkinActivo());
        assertTrue(meta.isModuleEnabled(ModuloEnum.PAGOS));
        assertTrue(meta.isModuleEnabled("PAGOS"));
        assertFalse(meta.isModuleEnabled(ModuloEnum.VIAJES));
        assertFalse(meta.isModuleEnabled(ModuloEnum.CHECKIN));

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
    @DisplayName("M-01: Consultas negativas se cachean en Caffeine y evitan reconsultas repetidas a BD")
    @SuppressWarnings("unchecked")
    void testConsultasNegativasSeCachean() {
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any()))
                .thenThrow(new EmptyResultDataAccessException(1));

        for (int i = 0; i < 10; i++) {
            Optional<TenantMetadataCacheService.TenantMetadata> result = service.getTenantMetadata("evt_no_existe");
            assertTrue(result.isEmpty(), "Debe retornar Optional.empty()");
        }

        // Assert: La base de datos solo se consulta 1 vez; las siguientes 9 veces se sirven desde la caché
        verify(jdbcTemplate, times(1)).queryForObject(anyString(), any(RowMapper.class), any());
    }

    @Test
    @DisplayName("M-01: Búsqueda segregada usa consultas sin CAST ni OR para UUID, tenant_id y slug")
    @SuppressWarnings("unchecked")
    void testBusquedaSegregadaPorTipo() {
        UUID eventoId = UUID.randomUUID();
        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                eventoId, "evt_segregado", "slug-segregado", UUID.randomUUID(), true,
                Set.of(ModuloEnum.PAGOS)
        );

        when(jdbcTemplate.queryForObject(contains("e.id = ?"), any(RowMapper.class), eq(eventoId)))
                .thenReturn(dummy);
        when(jdbcTemplate.queryForObject(contains("e.tenant_id = ?"), any(RowMapper.class), eq("evt_segregado")))
                .thenReturn(dummy);
        when(jdbcTemplate.queryForObject(contains("e.slug = ?"), any(RowMapper.class), eq("slug-segregado")))
                .thenReturn(dummy);

        // Búsqueda por UUID
        Optional<TenantMetadataCacheService.TenantMetadata> porId = service.getTenantMetadata(eventoId.toString());
        assertTrue(porId.isPresent());
        verify(jdbcTemplate).queryForObject(contains("e.id = ?"), any(RowMapper.class), eq(eventoId));

        service.evictAll();

        // Búsqueda por tenant_id
        Optional<TenantMetadataCacheService.TenantMetadata> porTenant = service.getTenantMetadata("evt_segregado");
        assertTrue(porTenant.isPresent());
        verify(jdbcTemplate).queryForObject(contains("e.tenant_id = ?"), any(RowMapper.class), eq("evt_segregado"));

        service.evictAll();

        // Búsqueda por slug
        Optional<TenantMetadataCacheService.TenantMetadata> porSlug = service.getTenantMetadata("slug-segregado");
        assertTrue(porSlug.isPresent());
        verify(jdbcTemplate).queryForObject(contains("e.slug = ?"), any(RowMapper.class), eq("slug-segregado"));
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
        assertFalse(dummy.isModuleEnabled(ModuloEnum.CHECKIN));
    }

    @Test
    @DisplayName("isModuleEnabled y RowMapper evalúan ModuloEnum.CHECKIN y devuelven false cuando no existe event_configurations")
    void testModuloCheckinYOptInSinConfig() throws Exception {
        TenantMetadataCacheService.TenantMetadata withCheckin = new TenantMetadataCacheService.TenantMetadata(
                UUID.randomUUID(), "evt_checkin", "checkin-slug", UUID.randomUUID(), true,
                Set.of(ModuloEnum.CHECKIN)
        );
        assertTrue(withCheckin.checkinActivo());
        assertTrue(withCheckin.isModuleEnabled(ModuloEnum.CHECKIN));
        assertFalse(withCheckin.isModuleEnabled(ModuloEnum.NOTIFICACIONES));

        java.lang.reflect.Field rowMapperField = TenantMetadataCacheService.class.getDeclaredField("rowMapper");
        rowMapperField.setAccessible(true);
        @SuppressWarnings("unchecked")
        RowMapper<TenantMetadataCacheService.TenantMetadata> mapper =
                (RowMapper<TenantMetadataCacheService.TenantMetadata>) rowMapperField.get(service);

        java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
        UUID id = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        when(rs.getObject("evento_id", UUID.class)).thenReturn(id);
        when(rs.getString("tenant_id")).thenReturn("evt_sin_config");
        when(rs.getString("slug")).thenReturn("sin-config");
        when(rs.getObject("organizador_id", UUID.class)).thenReturn(orgId);
        when(rs.getBoolean("activo")).thenReturn(true);
        when(rs.getObject("pagos_activo")).thenReturn(null);

        TenantMetadataCacheService.TenantMetadata sinConfig = mapper.mapRow(rs, 0);
        assertNotNull(sinConfig);
        assertFalse(sinConfig.pagosActivo());
        assertFalse(sinConfig.notificacionesActivo());
        assertFalse(sinConfig.checkinActivo());
        assertFalse(sinConfig.isModuleEnabled(ModuloEnum.CHECKIN));
        assertFalse(sinConfig.isModuleEnabled(ModuloEnum.NOTIFICACIONES));
    }
}
