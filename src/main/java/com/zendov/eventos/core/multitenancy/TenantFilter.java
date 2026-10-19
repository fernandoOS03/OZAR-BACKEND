package com.zendov.eventos.core.multitenancy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.zendov.eventos.core.security.jwt.JwtUtil;
import io.jsonwebtoken.Claims;

import java.io.IOException;
import java.util.List;

/**
 * Filtro HTTP que resuelve el tenant del request a partir del encabezado {@code X-Tenant-ID}
 * o del claim {@code tenant_id} en el JWT para rutas del scanner y sync.
 * Valida y previene ataques cross-tenant rechazando peticiones donde el token no coincida con X-Tenant-ID.
 */
@Slf4j
@Component
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";

    private final JdbcTemplate jdbcTemplate;
    private final TenantMigrationService tenantMigrationService;
    private final JwtUtil jwtUtil;

    public TenantFilter(JdbcTemplate jdbcTemplate, 
                        @Lazy TenantMigrationService tenantMigrationService,
                        @Lazy JwtUtil jwtUtil) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantMigrationService = tenantMigrationService;
        this.jwtUtil = jwtUtil;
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

        // 1. Extraer JWT si existe
        String tenantFromJwt = null;
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ") && jwtUtil != null) {
            String token = authHeader.substring(7).trim();
            try {
                Claims claims = jwtUtil.obtenerDatos(token);
                tenantFromJwt = claims.get("tenant_id", String.class);
                if (tenantFromJwt == null || tenantFromJwt.isBlank()) {
                    tenantFromJwt = claims.get("tenantId", String.class);
                }
                if (tenantFromJwt != null) {
                    tenantFromJwt = tenantFromJwt.trim();
                }
            } catch (Exception e) {
                log.debug("[TenantFilter] Error extrayendo claims de JWT: {}", e.getMessage());
            }
        }

        String tenantHeader = request.getHeader(TENANT_HEADER);
        boolean hasTenantHeader = tenantHeader != null && !tenantHeader.trim().isEmpty() 
                && !"undefined".equalsIgnoreCase(tenantHeader.trim()) 
                && !"null".equalsIgnoreCase(tenantHeader.trim());

        if (hasTenantHeader) {
            tenantHeader = tenantHeader.trim();
        }

        // 2. Validación de coincidencia estricta entre JWT y X-Tenant-ID si ambos están presentes
        if (tenantFromJwt != null && hasTenantHeader) {
            String resolvedJwtTenant = resolveTenantWithoutJpa(tenantFromJwt);
            String resolvedHeaderTenant = resolveTenantWithoutJpa(tenantHeader);

            if (resolvedJwtTenant == null || resolvedHeaderTenant == null 
                    || !resolvedJwtTenant.equalsIgnoreCase(resolvedHeaderTenant)) {
                log.warn("[TenantFilter] Bloqueado intento cross-tenant. JWT: '{}', Header: '{}' para {}",
                        tenantFromJwt, tenantHeader, uri);
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(
                    "{\"error\": \"Acceso denegado: El token pertenece a otro evento\"}"
                );
                return;
            }
        }

        // 3. Endpoint público o global
        if (isGlobalPublicPath(uri)) {
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
            try {
                filterChain.doFilter(request, response);
            } finally {
                TenantContext.clear();
            }
            return;
        }

        // 4. Si el token trae tenant_id para endpoints de scanner o sync
        if (tenantFromJwt != null && !tenantFromJwt.isBlank()) {
            String resolvedTenant = resolveTenantWithoutJpa(tenantFromJwt);
            if (resolvedTenant != null) {
                tenantMigrationService.ensureTenantMigrated(resolvedTenant);
                TenantContext.setCurrentTenant(resolvedTenant);
                try {
                    filterChain.doFilter(request, response);
                } finally {
                    TenantContext.clear();
                }
                return;
            }
        }

        // 5. Fallback a X-Tenant-ID
        if (hasTenantHeader) {
            String resolvedTenantId = resolveTenantWithoutJpa(tenantHeader);

            if (resolvedTenantId == null) {
                if (!isTenantScopedPath(uri)) {
                    TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
                } else {
                    log.warn("[TenantFilter] Header X-Tenant-ID '{}' no pudo ser resuelto a un evento para {}", tenantHeader, uri);
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.setCharacterEncoding("UTF-8");
                    response.getWriter().write(
                        "{\"error\": \"Tenant o Evento inválido: " + tenantHeader + "\"}"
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
        if (tenantHeader == null || tenantHeader.isBlank()) {
            return null;
        }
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
            WHERE (tenant_id = ? OR CAST(id AS text) = ? OR slug = ? OR slug = ?) 
            ORDER BY activo DESC 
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

    private boolean isTenantScopedPath(String uri) {
        if (uri == null || (!uri.startsWith("/api/v1/") && !uri.startsWith("/api/tickets/") && !uri.startsWith("/sync/"))) {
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
                || uri.equals("/api/v1/scanner/auth")
                || (uri.startsWith("/api/v1/scanner/eventos/") && uri.endsWith("/staff"));
    }
}
