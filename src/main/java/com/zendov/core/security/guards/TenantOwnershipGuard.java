package com.zendov.core.security.guards;

import com.zendov.core.exceptions.EventFinishedException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.core.security.CustomUserDetails;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

/**
 * Componente de seguridad centralizado para validar que el usuario autenticado
 * sea legítimo propietario (organizador) del recurso/tenant al que intenta acceder.
 *
 * Utiliza TenantMetadataCacheService como SSoT (Single Source of Truth) para resolver
 * la metadata de eventos y tenants.
 */
@Slf4j
@Component("tenantOwnershipGuard")
public class TenantOwnershipGuard {

    private final TenantMetadataCacheService tenantMetadataCacheService;

    public record EventMetadata(
            UUID id,
            String tenantId,
            UUID organizadorId,
            boolean activo,
            boolean finalizado) {

        public EventMetadata(UUID id, String tenantId, UUID organizadorId, boolean activo) {
            this(id, tenantId, organizadorId, activo, false);
        }
    }

    @Autowired
    public TenantOwnershipGuard(@Lazy TenantMetadataCacheService tenantMetadataCacheService) {
        this.tenantMetadataCacheService = Objects.requireNonNull(tenantMetadataCacheService, "tenantMetadataCacheService no puede ser null");
    }

    public TenantOwnershipGuard(org.springframework.jdbc.core.JdbcTemplate jdbcTemplate) {
        this(new com.zendov.core.multitenancy.TenantMetadataCacheService(jdbcTemplate));
    }

    public TenantOwnershipGuard(org.springframework.jdbc.core.JdbcTemplate jdbcTemplate, TenantMetadataCacheService tenantMetadataCacheService) {
        this(tenantMetadataCacheService != null ? tenantMetadataCacheService : new com.zendov.core.multitenancy.TenantMetadataCacheService(jdbcTemplate));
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
        return tenantMetadataCacheService.getTenantMetadata(tenantId)
                .map(m -> new EventMetadata(m.eventoId(), m.schemaName(), m.ownerId(), m.activo(), m.finalizado()))
                .orElse(null);
    }

    public EventMetadata getMetadataByEventoId(UUID eventoId) {
        if (eventoId == null) {
            return null;
        }
        return tenantMetadataCacheService.getTenantMetadata(eventoId.toString())
                .map(m -> new EventMetadata(m.eventoId(), m.schemaName(), m.ownerId(), m.activo(), m.finalizado()))
                .orElse(null);
    }

    /**
     * Valida que el evento no esté en estado FINALIZADO para operaciones de escritura.
     */
    public void assertEventoEditable(UUID eventoId) {
        EventMetadata metadata = getMetadataByEventoId(eventoId);
        if (metadata != null && metadata.finalizado()) {
            throw new EventFinishedException("El evento está finalizado en modo solo lectura. Reábrelo para realizar cambios.");
        }
    }

    public void evict(UUID eventoId) {
        if (eventoId == null) return;
        tenantMetadataCacheService.evict(eventoId);
        log.debug("[TenantOwnershipGuard] Caché invalidada para evento ID: {}", eventoId);
    }

    public void evictByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) return;
        tenantMetadataCacheService.evictByTenant(tenantId);
        log.debug("[TenantOwnershipGuard] Caché invalidada para tenant: {}", tenantId);
    }

    public void evictAll() {
        tenantMetadataCacheService.evictAll();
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
