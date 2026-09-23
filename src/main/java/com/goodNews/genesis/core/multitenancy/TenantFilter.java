package com.goodNews.genesis.core.multitenancy;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

/**
 * Filtro HTTP que resuelve el tenant del request a partir del encabezado {@code X-Tenant-ID}.
 * Soporta identificadores de tenant nativos (ej: "evt_campamento"), UUID del evento y slug.
 */
@Slf4j
@Component
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";

    private final EventoRepository eventoRepository;
    private final TenantMigrationService tenantMigrationService;

    public TenantFilter(@Lazy EventoRepository eventoRepository, @Lazy TenantMigrationService tenantMigrationService) {
        this.eventoRepository = eventoRepository;
        this.tenantMigrationService = tenantMigrationService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        // Ignorar solicitudes OPTIONS (CORS preflight)
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String tenantHeader = request.getHeader(TENANT_HEADER);

        if (tenantHeader != null && !tenantHeader.trim().isEmpty()) {
            tenantHeader = tenantHeader.trim();
            String resolvedTenantId = null;

            // 1. Intentar buscar por tenantId nativo exacto
            Optional<EventoEntity> evOpt = eventoRepository.findByTenantId(tenantHeader);
            if (evOpt.isPresent() && evOpt.get().isActivo()) {
                resolvedTenantId = evOpt.get().getTenantId();
            } else if (eventoRepository.existsByTenantIdAndActivoTrue(tenantHeader)) {
                resolvedTenantId = tenantHeader;
            } else {
                // 2. Intentar buscar por UUID de evento
                try {
                    UUID id = UUID.fromString(tenantHeader);
                    Optional<EventoEntity> ev = eventoRepository.findById(id);
                    if (ev.isPresent() && ev.get().isActivo()) {
                        resolvedTenantId = ev.get().getTenantId();
                    }
                } catch (IllegalArgumentException ignored) {
                    // 3. Intentar buscar por slug de evento
                    Optional<EventoEntity> ev = eventoRepository.findBySlug(tenantHeader);
                    if (ev.isPresent() && ev.get().isActivo()) {
                        resolvedTenantId = ev.get().getTenantId();
                    } else if (tenantHeader.startsWith("evt_")) {
                        // 4. Fallback si se pasa tenantId como 'evt_slug'
                        String slugFallback = tenantHeader.substring(4).replace('_', '-');
                        Optional<EventoEntity> evFb = eventoRepository.findBySlug(slugFallback);
                        if (evFb.isPresent() && evFb.get().isActivo()) {
                            resolvedTenantId = evFb.get().getTenantId();
                        }
                    }
                }
            }

            if (resolvedTenantId == null) {
                log.warn("[TenantFilter] Header X-Tenant-ID '{}' no pudo ser resuelto a un evento activo", tenantHeader);
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(
                    "{\"error\": \"Tenant o Evento inválido o inactivo: " + tenantHeader + "\"}"
                );
                return;
            }

            tenantMigrationService.ensureTenantMigrated(resolvedTenantId);
            TenantContext.setCurrentTenant(resolvedTenantId);
        } else {
            String uri = request.getRequestURI();
            if (isTenantScopedPath(uri)) {
                log.warn("[TenantFilter] Petición a recurso del tenant sin encabezado X-Tenant-ID: {}", uri);
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(
                    "{\"error\": \"Se requiere el encabezado 'X-Tenant-ID' para acceder a este recurso del tenant\"}"
                );
                return;
            }
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * Determina si la ruta requiere obligatoriamente el contexto de un tenant.
     * Por defecto, cualquier endpoint dentro de '/api/v1/' se considera de un tenant,
     * A MENOS que pertenezca explícitamente a un módulo global/público (esquema 'public').
     * Esto evita tener que modificar este filtro cada vez que se cree un nuevo módulo de tenant.
     */
    private boolean isTenantScopedPath(String uri) {
        if (uri == null || !uri.startsWith("/api/v1/")) {
            return false;
        }

        return !isGlobalPublicPath(uri);
    }

    private boolean isGlobalPublicPath(String uri) {
        return uri.startsWith("/api/v1/eventos")
                || uri.startsWith("/api/v1/admin/eventos")
                || uri.startsWith("/api/v1/usuarios")
                || uri.startsWith("/api/v1/plantillas-campo")
                || uri.startsWith("/api/v1/correos/plantillas")
                || uri.startsWith("/api/v1/catalogos");
    }
}
