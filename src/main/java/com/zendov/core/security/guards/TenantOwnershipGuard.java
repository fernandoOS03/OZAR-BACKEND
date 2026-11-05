package com.zendov.core.security.guards;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.CustomUserDetails;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Guard Centralizado de Ownership para sistemas Multi-Tenant (TENANT-01, TENANT-05, AUTH-11b-f).
 * Valida y cachea con TTL de 2 minutos la relación eventoId <-> tenantId <-> organizadorId y el flag activo.
 */
@Slf4j
@Component("tenantOwnershipGuard")
public class TenantOwnershipGuard {

    private static final long CACHE_TTL_MS = 2 * 60 * 1000L; // 2 minutos

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, EventMetadata> cacheByTenantId = new ConcurrentHashMap<>();
    private final Map<UUID, EventMetadata> cacheByEventoId = new ConcurrentHashMap<>();

    public record EventMetadata(
            UUID id,
            String tenantId,
            UUID organizadorId,
            boolean activo,
            long timestamp) {
        public boolean isExpired() {
            return System.currentTimeMillis() - timestamp > CACHE_TTL_MS;
        }
    }

    public TenantOwnershipGuard(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Valida que el principal actual sea propietario o tenga autorización sobre el tenant especificado.
     * Lanza AccessDeniedException (HTTP 403) si no coincide.
     */
    public void assertCurrentUserOwnsTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }

        CustomUserDetails currentUser = getCurrentUser();
        String safeTenant = tenantId.trim();

        if (currentUser.isStaff()) {
            String staffTenant = currentUser.getTenantId();
            if (staffTenant == null || !staffTenant.equalsIgnoreCase(safeTenant)) {
                log.warn("[TenantOwnershipGuard] Acceso denegado: Token de staff con tenant '{}' intentó acceder a '{}'",
                        staffTenant, safeTenant);
                throw new AccessDeniedException("Tenant inválido o no autorizado");
            }
            return;
        }

        // Usuario regular (SCOPE_USER - Owner Only)
        EventMetadata metadata = getMetadataByTenant(safeTenant);
        if (metadata == null) {
            log.warn("[TenantOwnershipGuard] Tenant no resuelto en BD: '{}'", safeTenant);
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }

        if (!metadata.activo()) {
            log.warn("[TenantOwnershipGuard] Tenant '{}' pertenece a un evento inactivo", safeTenant);
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }

        if (metadata.organizadorId() == null || !metadata.organizadorId().equals(currentUser.getUserId())) {
            log.warn("[TenantOwnershipGuard] Violación IDOR: Usuario '{}' intentó acceder al tenant '{}' cuyo dueño es '{}'",
                    currentUser.getUserId(), safeTenant, metadata.organizadorId());
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }
    }

    /**
     * Valida que el principal actual sea propietario o tenga autorización sobre el eventoId especificado.
     * Lanza AccessDeniedException (HTTP 403) si no coincide.
     */
    public void assertCurrentUserOwnsEvento(UUID eventoId) {
        if (eventoId == null) {
            throw new AccessDeniedException("Evento no encontrado o no autorizado");
        }

        CustomUserDetails currentUser = getCurrentUser();

        if (currentUser.isStaff()) {
            UUID staffEventoId = currentUser.getEventoId();
            if (staffEventoId == null || !staffEventoId.equals(eventoId)) {
                log.warn("[TenantOwnershipGuard] Acceso denegado: Token de staff con evento '{}' intentó acceder a '{}'",
                        staffEventoId, eventoId);
                throw new AccessDeniedException("Tenant inválido o no autorizado");
            }
            return;
        }

        // Usuario regular (SCOPE_USER - Owner Only)
        EventMetadata metadata = getMetadataByEventoId(eventoId);
        if (metadata == null) {
            log.warn("[TenantOwnershipGuard] Evento no encontrado en BD: '{}'", eventoId);
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }

        if (!metadata.activo()) {
            log.warn("[TenantOwnershipGuard] Evento '{}' está inactivo", eventoId);
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }

        if (metadata.organizadorId() == null || !metadata.organizadorId().equals(currentUser.getUserId())) {
            log.warn("[TenantOwnershipGuard] Violación IDOR: Usuario '{}' intentó acceder al evento '{}' cuyo dueño es '{}'",
                    currentUser.getUserId(), eventoId, metadata.organizadorId());
            throw new AccessDeniedException("Tenant inválido o no autorizado");
        }
    }

    /**
     * Valida que un usuario sea el organizador/dueño de un evento específico (usado por AlmacenamientoService).
     */
    public EventMetadata assertUserOwnsEvento(UUID eventoId, UUID userId) {
        if (eventoId == null) {
            throw new AccessDeniedException("El identificador del evento es obligatorio");
        }
        if (userId == null) {
            throw new AccessDeniedException("Usuario no autenticado");
        }

        EventMetadata metadata = getMetadataByEventoId(eventoId);
        if (metadata == null) {
            throw new AccessDeniedException("Evento no encontrado");
        }

        if (metadata.organizadorId() == null || !metadata.organizadorId().equals(userId)) {
            log.warn("Violación de propiedad: Usuario {} intentó operar sobre evento {} de organizador {}",
                    userId, eventoId, metadata.organizadorId());
            throw new AccessDeniedException("Acceso denegado: el usuario no es el organizador propietario de este evento");
        }

        return metadata;
    }

    public EventMetadata getMetadataByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        String key = tenantId.trim().toLowerCase();
        EventMetadata cached = cacheByTenantId.get(key);
        if (cached != null && !cached.isExpired()) {
            return cached;
        }

        String sql = """
            SELECT id, tenant_id, organizador_id, activo
            FROM public.eventos
            WHERE LOWER(tenant_id) = LOWER(?) OR LOWER(slug) = LOWER(?)
            ORDER BY activo DESC
            LIMIT 1
        """;

        try {
            EventMetadata meta = jdbcTemplate.queryForObject(sql, (rs, rowNum) -> {
                String idStr = rs.getString("id");
                UUID id = idStr != null ? UUID.fromString(idStr) : null;
                String tId = rs.getString("tenant_id");
                String orgStr = rs.getString("organizador_id");
                UUID orgId = orgStr != null ? UUID.fromString(orgStr) : null;
                boolean act = rs.getBoolean("activo");
                return new EventMetadata(id, tId, orgId, act, System.currentTimeMillis());
            }, tenantId, tenantId);

            if (meta != null) {
                cacheMetadata(meta);
            }
            return meta;
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public EventMetadata getMetadataByEventoId(UUID eventoId) {
        if (eventoId == null) {
            return null;
        }
        EventMetadata cached = cacheByEventoId.get(eventoId);
        if (cached != null && !cached.isExpired()) {
            return cached;
        }

        String sql = """
            SELECT id, tenant_id, organizador_id, activo
            FROM public.eventos
            WHERE id = ?
            LIMIT 1
        """;

        try {
            EventMetadata meta = jdbcTemplate.queryForObject(sql, (rs, rowNum) -> {
                String idStr = rs.getString("id");
                UUID id = idStr != null ? UUID.fromString(idStr) : null;
                String tId = rs.getString("tenant_id");
                String orgStr = rs.getString("organizador_id");
                UUID orgId = orgStr != null ? UUID.fromString(orgStr) : null;
                boolean act = rs.getBoolean("activo");
                return new EventMetadata(id, tId, orgId, act, System.currentTimeMillis());
            }, eventoId);

            if (meta != null) {
                cacheMetadata(meta);
            }
            return meta;
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    private void cacheMetadata(EventMetadata meta) {
        if (meta == null) return;
        if (meta.id() != null) {
            cacheByEventoId.put(meta.id(), meta);
        }
        if (meta.tenantId() != null) {
            cacheByTenantId.put(meta.tenantId().toLowerCase(), meta);
        }
    }

    public void evict(UUID eventoId) {
        if (eventoId == null) return;
        EventMetadata removed = cacheByEventoId.remove(eventoId);
        if (removed != null && removed.tenantId() != null) {
            cacheByTenantId.remove(removed.tenantId().toLowerCase());
        } else {
            cacheByTenantId.entrySet().removeIf(e -> eventoId.equals(e.getValue().id()));
        }
        log.debug("[TenantOwnershipGuard] Caché invalidada para evento ID: {}", eventoId);
    }

    public void evictByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) return;
        String key = tenantId.trim().toLowerCase();
        EventMetadata removed = cacheByTenantId.remove(key);
        if (removed != null && removed.id() != null) {
            cacheByEventoId.remove(removed.id());
        }
        log.debug("[TenantOwnershipGuard] Caché invalidada para tenant: {}", tenantId);
    }

    public void evictAll() {
        cacheByTenantId.clear();
        cacheByEventoId.clear();
        log.debug("[TenantOwnershipGuard] Toda la caché de ownership ha sido limpiada");
    }

    private CustomUserDetails getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new AccessDeniedException("No autenticado");
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof CustomUserDetails cud) {
            return cud;
        }
        throw new AccessDeniedException("Principal inválido o no autenticado");
    }
}
