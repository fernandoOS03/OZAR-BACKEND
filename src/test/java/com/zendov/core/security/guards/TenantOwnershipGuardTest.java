package com.zendov.core.security.guards;

import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.shared.enums.ModuloEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantOwnershipGuardTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private TenantMetadataCacheService tenantMetadataCacheService;

    private TenantOwnershipGuard guard;

    private static final String TENANT_ID = "evt_congreso_2026";
    private UUID eventoId;
    private UUID ownerId;
    private UUID attackerId;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        attackerId = UUID.randomUUID();

        guard = new TenantOwnershipGuard(jdbcTemplate, tenantMetadataCacheService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateUser(UUID userId, String tokenType, String tenantId, UUID evId) {
        CustomUserDetails userDetails = new CustomUserDetails(
                userId,
                "test@zendov.com",
                tokenType,
                evId,
                tenantId
        );
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userDetails, null, userDetails.getAuthorities()
        );
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    @DisplayName("assertCurrentUserOwnsTenant: Dueño legítimo accede exitosamente")
    void testAssertCurrentUserOwnsTenant_Success() {
        authenticateUser(ownerId, CustomUserDetails.TOKEN_TYPE_USER, null, null);

        TenantMetadataCacheService.TenantMetadata metadata = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true, Set.of(ModuloEnum.PAGOS)
        );
        when(tenantMetadataCacheService.getTenantMetadata(TENANT_ID)).thenReturn(Optional.of(metadata));

        assertDoesNotThrow(() -> guard.assertCurrentUserOwnsTenant(TENANT_ID));
        verify(tenantMetadataCacheService).getTenantMetadata(TENANT_ID);
    }

    @Test
    @DisplayName("assertCurrentUserOwnsTenant: Violación IDOR bloquea usuario no propietario")
    void testAssertCurrentUserOwnsTenant_IdorBlocked() {
        authenticateUser(attackerId, CustomUserDetails.TOKEN_TYPE_USER, null, null);

        TenantMetadataCacheService.TenantMetadata metadata = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true, Set.of(ModuloEnum.PAGOS)
        );
        when(tenantMetadataCacheService.getTenantMetadata(TENANT_ID)).thenReturn(Optional.of(metadata));

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> guard.assertCurrentUserOwnsTenant(TENANT_ID));
        assertEquals("Tenant inválido o no autorizado", ex.getMessage());
    }

    @Test
    @DisplayName("assertCurrentUserOwnsTenant: Tenant inactivo es denegado")
    void testAssertCurrentUserOwnsTenant_InactiveTenantBlocked() {
        authenticateUser(ownerId, CustomUserDetails.TOKEN_TYPE_USER, null, null);

        TenantMetadataCacheService.TenantMetadata metadata = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, false, Collections.emptySet()
        );
        when(tenantMetadataCacheService.getTenantMetadata(TENANT_ID)).thenReturn(Optional.of(metadata));

        assertThrows(AccessDeniedException.class, () -> guard.assertCurrentUserOwnsTenant(TENANT_ID));
    }

    @Test
    @DisplayName("assertCurrentUserOwnsTenant: Staff con tenant asignado coincide exitosamente")
    void testAssertCurrentUserOwnsTenant_StaffMatching() {
        authenticateUser(UUID.randomUUID(), CustomUserDetails.TOKEN_TYPE_STAFF, TENANT_ID, eventoId);

        assertDoesNotThrow(() -> guard.assertCurrentUserOwnsTenant(TENANT_ID));
        verifyNoInteractions(tenantMetadataCacheService);
    }

    @Test
    @DisplayName("assertCurrentUserOwnsTenant: Staff con token de otro tenant es bloqueado (cross-tenant)")
    void testAssertCurrentUserOwnsTenant_StaffCrossTenantBlocked() {
        authenticateUser(UUID.randomUUID(), CustomUserDetails.TOKEN_TYPE_STAFF, "evt_otro_tenant", UUID.randomUUID());

        assertThrows(AccessDeniedException.class, () -> guard.assertCurrentUserOwnsTenant(TENANT_ID));
    }

    @Test
    @DisplayName("assertCurrentUserOwnsEvento: Dueño legítimo accede exitosamente por eventoId")
    void testAssertCurrentUserOwnsEvento_Success() {
        authenticateUser(ownerId, CustomUserDetails.TOKEN_TYPE_USER, null, null);

        TenantMetadataCacheService.TenantMetadata metadata = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true, Set.of(ModuloEnum.PAGOS)
        );
        when(tenantMetadataCacheService.getTenantMetadata(eventoId.toString())).thenReturn(Optional.of(metadata));

        assertDoesNotThrow(() -> guard.assertCurrentUserOwnsEvento(eventoId));
        verify(tenantMetadataCacheService).getTenantMetadata(eventoId.toString());
    }

    @Test
    @DisplayName("assertUserOwnsEvento: Validación directa de propietario retorna EventMetadata")
    void testAssertUserOwnsEvento_Success() {
        TenantMetadataCacheService.TenantMetadata metadata = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "congreso-2026", ownerId, true, Set.of(ModuloEnum.PAGOS)
        );
        when(tenantMetadataCacheService.getTenantMetadata(eventoId.toString())).thenReturn(Optional.of(metadata));

        TenantOwnershipGuard.EventMetadata result = guard.assertUserOwnsEvento(eventoId, ownerId);
        assertNotNull(result);
        assertEquals(eventoId, result.id());
        assertEquals(TENANT_ID, result.tenantId());
        assertEquals(ownerId, result.organizadorId());
        assertTrue(result.activo());
    }

    @Test
    @DisplayName("Delegación de evict, evictByTenant y evictAll a TenantMetadataCacheService")
    void testEvictDelegation() {
        guard.evict(eventoId);
        verify(tenantMetadataCacheService).evict(eventoId);

        guard.evictByTenant(TENANT_ID);
        verify(tenantMetadataCacheService).evictByTenant(TENANT_ID);

        guard.evictAll();
        verify(tenantMetadataCacheService).evictAll();
    }

    @Test
    @DisplayName("Fallback a JdbcTemplate cuando TenantMetadataCacheService es nulo")
    @SuppressWarnings("unchecked")
    void testFallbackWhenTenantMetadataCacheServiceIsNull() {
        TenantOwnershipGuard standaloneGuard = new TenantOwnershipGuard(jdbcTemplate, null);

        TenantMetadataCacheService.TenantMetadata dummy = new TenantMetadataCacheService.TenantMetadata(
                eventoId, TENANT_ID, "slug-test", ownerId, true, Collections.emptySet()
        );
        when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any()))
                .thenReturn(dummy);

        TenantOwnershipGuard.EventMetadata result = standaloneGuard.getMetadataByTenant(TENANT_ID);
        assertNotNull(result);
        assertEquals(TENANT_ID, result.tenantId());
        assertEquals(ownerId, result.organizadorId());
    }
}
