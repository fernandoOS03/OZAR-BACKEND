package com.goodNews.genesis.core.multitenancy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Filtro HTTP que resuelve el tenant del request a partir del encabezado {@code X-Tenant-ID}.
 * Soporta identificadores de tenant nativos (ej: "evt_campamento"), UUID del evento y slug.
 * Usa JdbcTemplate para evitar la inicialización prematura de JPA/Hibernate con el schema 'public'.
 */
@Slf4j
@Component
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";

    private final JdbcTemplate jdbcTemplate;
    private final TenantMigrationService tenantMigrationService;

    public TenantFilter(JdbcTemplate jdbcTemplate, @Lazy TenantMigrationService tenantMigrationService) {
        this.jdbcTemplate = jdbcTemplate;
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

        String uri = request.getRequestURI();
        if (isGlobalPublicPath(uri)) {
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
            try {
                filterChain.doFilter(request, response);
            } finally {
                TenantContext.clear();
            }
            return;
        }

        String tenantHeader = request.getHeader(TENANT_HEADER);
        boolean hasValidTenantHeader = tenantHeader != null && !tenantHeader.trim().isEmpty() 
                && !"undefined".equalsIgnoreCase(tenantHeader.trim()) 
                && !"null".equalsIgnoreCase(tenantHeader.trim());

        if (hasValidTenantHeader) {
            tenantHeader = tenantHeader.trim();
            String resolvedTenantId = resolveTenantWithoutJpa(tenantHeader);

            if (resolvedTenantId == null) {
                if (!isTenantScopedPath(uri)) {
                    TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
                } else {
                    log.warn("[TenantFilter] Header X-Tenant-ID '{}' no pudo ser resuelto a un evento activo para {}", tenantHeader, uri);
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write(
                        "{\"error\": \"Tenant o Evento inválido o inactivo: " + tenantHeader + "\"}"
                    );
                    return;
                }
            } else {
                tenantMigrationService.ensureTenantMigrated(resolvedTenantId);
                TenantContext.setCurrentTenant(resolvedTenantId);
            }
        } else {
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

    private static final long CACHE_TTL_MS = 300_000L; // 5 minutos
    private final java.util.Map<String, CachedTenantResolution> tenantCache = new java.util.concurrent.ConcurrentHashMap<>();

    private static record CachedTenantResolution(String tenantId, long timestamp) {
        boolean isExpired() {
            return System.currentTimeMillis() - timestamp > CACHE_TTL_MS;
        }
    }

    private String resolveTenantWithoutJpa(String tenantHeader) {
        CachedTenantResolution cached = tenantCache.get(tenantHeader);
        if (cached != null && !cached.isExpired()) {
            return cached.tenantId();
        }

        String slugFallback = null;
        if (tenantHeader.startsWith("evt_")) {
            slugFallback = tenantHeader.substring(4).replace('_', '-');
        }

        String sql = """
            SELECT tenant_id FROM public.eventos 
            WHERE activo = true 
              AND (tenant_id = ? OR CAST(id AS text) = ? OR slug = ? OR slug = ?) 
            LIMIT 1
        """;

        List<String> results = jdbcTemplate.query(
            sql,
            (rs, rowNum) -> rs.getString("tenant_id"),
            tenantHeader, tenantHeader, tenantHeader, slugFallback != null ? slugFallback : tenantHeader
        );

        String resolved = !results.isEmpty() ? results.get(0) : null;
        if (resolved != null) {
            tenantCache.put(tenantHeader, new CachedTenantResolution(resolved, System.currentTimeMillis()));
        }
        return resolved;
    }

    /**
     * Determina si la ruta requiere obligatoriamente el contexto de un tenant.
     * Por defecto, cualquier endpoint dentro de '/api/v1/' se considera de un tenant,
     * A MENOS que pertenezca explícitamente a un módulo global/público (esquema 'public').
     * Esto evita tener que modificar este filtro cada vez que se cree un nuevo módulo de tenant.
     */
    private boolean isTenantScopedPath(String uri) {
        if (uri == null || (!uri.startsWith("/api/v1/") && !uri.startsWith("/api/tickets/"))) {
            return false;
        }

        return !isGlobalPublicPath(uri);
    }

    private boolean isGlobalPublicPath(String uri) {
        return uri.startsWith("/api/v1/eventos")
                || uri.startsWith("/api/v1/admin/eventos")
                || uri.startsWith("/api/v1/usuarios")
                || uri.startsWith("/api/v1/almacenamiento")
                || uri.startsWith("/api/v1/plantillas-campo")
                || uri.startsWith("/api/v1/correos/plantillas")
                || uri.startsWith("/api/v1/catalogos")
                || uri.startsWith("/api/v1/scanner");
    }
}

