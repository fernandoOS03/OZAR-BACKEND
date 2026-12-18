package com.zendov.core.multitenancy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.guards.TenantOwnershipGuard;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filtro HTTP que resuelve y valida el tenant del request (TENANT-01, TENANT-03, TENANT-08).
 * Garantiza aislamiento estricto validando ownership contra public.eventos antes de
 * establecer el esquema o tocar la base de datos del tenant.
 */
@Slf4j
@Component
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";
    private static final String ERROR_FORBIDDEN_JSON = "{\"error\": \"Tenant inválido o no autorizado\"}";

    private static final Pattern FOTOCHECKS_EXPORT_PATTERN = Pattern.compile("^/(?:api/v1/eventos|api/tickets/events)/([0-9a-fA-F\\-]{36})/(?:fotochecks|badges)/export.*$");
    private static final Pattern FOTOCHECKS_TENANT_PATH_PATTERN = Pattern.compile(
            "^/api/v1/eventos/[0-9a-fA-F\\-]{36}/(?:badge-config(?:/available-fields)?|badges/export)(?:/.*)?$");

    private final TenantMigrationService tenantMigrationService;
    private final TenantOwnershipGuard tenantOwnershipGuard;
    private final TenantMetadataCacheService tenantMetadataCacheService;

    @org.springframework.beans.factory.annotation.Autowired
    public TenantFilter(
            @Lazy TenantMigrationService tenantMigrationService,
            @Lazy TenantOwnershipGuard tenantOwnershipGuard,
            @Lazy TenantMetadataCacheService tenantMetadataCacheService) {
        this.tenantMigrationService = Objects.requireNonNull(tenantMigrationService, "tenantMigrationService no puede ser null");
        this.tenantOwnershipGuard = Objects.requireNonNull(tenantOwnershipGuard, "tenantOwnershipGuard no puede ser null");
        this.tenantMetadataCacheService = Objects.requireNonNull(tenantMetadataCacheService, "tenantMetadataCacheService no puede ser null");
    }

    public TenantFilter(
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            TenantMigrationService tenantMigrationService,
            TenantOwnershipGuard tenantOwnershipGuard) {
        this.tenantMigrationService = tenantMigrationService;
        this.tenantOwnershipGuard = tenantOwnershipGuard != null ? tenantOwnershipGuard : (jdbcTemplate != null ? new TenantOwnershipGuard(jdbcTemplate) : null);
        this.tenantMetadataCacheService = jdbcTemplate != null ? new TenantMetadataCacheService(jdbcTemplate) : null;
    }

    public TenantFilter(
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            TenantMigrationService tenantMigrationService,
            TenantOwnershipGuard tenantOwnershipGuard,
            TenantMetadataCacheService tenantMetadataCacheService) {
        this.tenantMigrationService = tenantMigrationService;
        this.tenantOwnershipGuard = tenantOwnershipGuard;
        this.tenantMetadataCacheService = tenantMetadataCacheService != null ? tenantMetadataCacheService : (jdbcTemplate != null ? new TenantMetadataCacheService(jdbcTemplate) : null);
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
        String method = request.getMethod();

        // 1. Endpoint global que no requiere contexto de tenant
        if (isGlobalPublicPath(uri)) {
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
            try {
                filterChain.doFilter(request, response);
            } finally {
                TenantContext.clear();
            }
            return;
        }

        // 2. Extraer usuario autenticado de SecurityContextHolder (poblado previamente por JwtFilter)
        CustomUserDetails currentUser = resolveCurrentUser();

        // 3. Extraer y resolver el identificador de tenant
        String rawTenant = extractTenantIdentifier(request, currentUser);
        boolean hasTenantHeader = rawTenant != null && !rawTenant.isBlank()
                && !"undefined".equalsIgnoreCase(rawTenant)
                && !"null".equalsIgnoreCase(rawTenant);

        String resolvedTenantId = null;
        if (hasTenantHeader) {
            resolvedTenantId = resolveTenantWithoutJpa(rawTenant);
        }

        // 4. Validar coincidencia de staff token vs tenant
        if (currentUser != null && currentUser.isStaff()) {
            String staffTenant = currentUser.getTenantId();
            if (staffTenant != null && !staffTenant.isBlank()) {
                String resolvedStaffTenant = resolveTenantWithoutJpa(staffTenant);
                if (resolvedTenantId != null && resolvedStaffTenant != null
                        && !resolvedTenantId.equalsIgnoreCase(resolvedStaffTenant)) {
                    log.warn("[TenantFilter] Bloqueado intento cross-tenant de STAFF. Token: '{}', Resuelto: '{}'",
                            staffTenant, resolvedTenantId);
                    sendForbidden(response);
                    return;
                }
                if (resolvedTenantId == null) {
                    resolvedTenantId = resolvedStaffTenant;
                }
            }
        }

        // 5. Gestión de rutas con alcance de tenant
        if (isTenantScopedPath(uri)) {
            if (resolvedTenantId == null) {
                // Si la ruta requiere tenant y no pudo resolverse
                if (isPublicRegistrationOrFormPath(uri, method)) {
                    // Si es formulario público y no se especificó tenant válido, rechazar con 403
                    sendForbidden(response);
                    return;
                }
                if (currentUser == null) {
                    // Petición anónima a recurso protegido -> dejar pasar con default para que Spring Security devuelva 401
                    TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
                    try {
                        filterChain.doFilter(request, response);
                    } finally {
                        TenantContext.clear();
                    }
                    return;
                } else {
                    log.warn("[TenantFilter] Header X-Tenant-ID no pudo ser resuelto a un evento activo para {}", uri);
                    sendForbidden(response);
                    return;
                }
            }

            // 6. Validación de Ownership para rutas protegidas
            if (!isPublicRegistrationOrFormPath(uri, method)) {
                if (currentUser != null) {
                    try {
                        tenantOwnershipGuard.assertCurrentUserOwnsTenant(resolvedTenantId);
                    } catch (Exception ex) {
                        log.warn("[TenantFilter] Rechazado acceso al tenant '{}' para el usuario actual: {}",
                                resolvedTenantId, ex.getMessage());
                        sendForbidden(response);
                        return;
                    }
                } else {
                    // Petición anónima a recurso con tenant -> pasa a Spring Security para que devuelva 401
                    TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
                    try {
                        filterChain.doFilter(request, response);
                    } finally {
                        TenantContext.clear();
                    }
                    return;
                }
            }

            // 6.1 Bloqueo por evento FINALIZADO (staff, registro público y mutaciones admin solo-lectura)
            boolean isFinalizado = tenantMetadataCacheService.getTenantMetadata(resolvedTenantId)
                    .map(TenantMetadataCacheService.TenantMetadata::finalizado)
                    .orElse(false);
            if (isFinalizado) {
                if (currentUser != null && currentUser.isStaff()) {
                    sendEventFinished(response, "El evento ya ha finalizado. Tus credenciales han sido deshabilitadas.");
                    return;
                }
                if (isPublicRegistrationOrFormPath(uri, method) && !"GET".equalsIgnoreCase(method)) {
                    sendEventFinished(response, "El evento ya ha finalizado y no admite nuevos registros.");
                    return;
                }
                if (currentUser != null && !currentUser.isStaff() && !"GET".equalsIgnoreCase(method)) {
                    sendEventFinished(response, "El evento está finalizado en modo solo lectura. Reábrelo para realizar cambios.");
                    return;
                }
            }

            // 7. Establecer esquema resuelto y autorizado
            tenantMigrationService.ensureTenantMigrated(resolvedTenantId);
            TenantContext.setCurrentTenant(resolvedTenantId);
        } else {
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private void sendForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(ERROR_FORBIDDEN_JSON);
    }

    private void sendEventFinished(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        String escaped = message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"status\":403,\"error\":\"EVENT_FINISHED\",\"code\":\"EVENT_FINISHED\",\"message\":\"" + escaped + "\"}");
    }

    private CustomUserDetails resolveCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CustomUserDetails cud) {
            return cud;
        }
        return null;
    }

    private String extractTenantIdentifier(HttpServletRequest request, CustomUserDetails currentUser) {
        String tenantHeader = request.getHeader(TENANT_HEADER);
        if (tenantHeader != null && !tenantHeader.isBlank()) {
            return tenantHeader.trim();
        }
        Matcher fotocheckMatcher = FOTOCHECKS_EXPORT_PATTERN.matcher(request.getRequestURI());
        if (fotocheckMatcher.matches()) {
            return fotocheckMatcher.group(1);
        }
        String paramEvento = request.getParameter("evento");
        if (paramEvento != null && !paramEvento.isBlank()) {
            return paramEvento.trim();
        }
        String paramSlug = request.getParameter("slug");
        if (paramSlug != null && !paramSlug.isBlank()) {
            return paramSlug.trim();
        }
        String paramTenant = request.getParameter("tenant");
        if (paramTenant != null && !paramTenant.isBlank()) {
            return paramTenant.trim();
        }
        if (currentUser != null && currentUser.isStaff() && currentUser.getTenantId() != null) {
            return currentUser.getTenantId().trim();
        }
        return null;
    }

    public void evict(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) return;
        String key = tenantId.trim();
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evictByTenant(key);
        }
        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.evictByTenant(key);
        }
        if (tenantMigrationService != null) {
            tenantMigrationService.evictTenant(key);
        }
    }

    public void evictAll() {
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evictAll();
        }
        if (tenantOwnershipGuard != null) {
            tenantOwnershipGuard.evictAll();
        }
        if (tenantMigrationService != null) {
            tenantMigrationService.evictAll();
        }
    }

    public String resolveTenantWithoutJpa(String tenantHeader) {
        if (tenantHeader == null || tenantHeader.isBlank()) {
            return null;
        }

        String cleanHeader = tenantHeader.trim();
        return tenantMetadataCacheService.getTenantMetadata(cleanHeader)
                .filter(TenantMetadataCacheService.TenantMetadata::activo)
                .map(TenantMetadataCacheService.TenantMetadata::schemaName)
                .orElse(null);
    }

    // C-02: Lista cerrada de (metodo, ruta)
    private static final Set<String> PUBLICAS = Set.of(
            "POST /api/v1/participantes",
            "GET /api/v1/formularios/campos",
            "POST /api/v1/scanner/auth",
            "POST /api/v1/participantes/viaje/verificar",
            "POST /api/v1/viajes/verificar",
            "POST /api/v1/viaje/verificar");

    private static final Pattern PATCH_VIAJE = Pattern.compile("^/api/v1/(viajes|viaje|participantes/viaje)/[0-9a-fA-F\\-]{36}$");
    private static final Pattern FORMULARIO_SLUG = Pattern.compile("^/api/v1/eventos/slug/[^/]+/formulario$");

    private boolean isPublicRegistrationOrFormPath(String uri, String method) {
        if (uri == null || method == null) {
            return false;
        }
        return PUBLICAS.contains(method.toUpperCase() + " " + uri)
                || ("PATCH".equalsIgnoreCase(method) && PATCH_VIAJE.matcher(uri).matches())
                || ("GET".equalsIgnoreCase(method) && FORMULARIO_SLUG.matcher(uri).matches());
    }

    private boolean isTenantScopedPath(String uri) {
        if (uri == null
                || (!uri.startsWith("/api/v1/") && !uri.startsWith("/api/tickets/") && !uri.startsWith("/sync/"))) {
            return false;
        }
        return !isGlobalPublicPath(uri);
    }

    private boolean isGlobalPublicPath(String uri) {
        if (uri != null && (uri.contains("/fotochecks/export")
                || FOTOCHECKS_TENANT_PATH_PATTERN.matcher(uri).matches())) {
            return false;
        }
        return uri.startsWith("/api/v1/eventos")
                || uri.startsWith("/api/v1/admin/eventos")
                // La autenticación es global: no depende de un evento/tenant.
                // Esto también permite reintentar el login cuando existe una cookie JWT obsoleta.
                || uri.startsWith("/api/v1/auth")
                || uri.startsWith("/api/v1/usuarios")
                || uri.startsWith("/api/v1/reportes")
                || uri.startsWith("/api/v1/scanner/sync/download")
                || uri.startsWith("/sync/download")
                || uri.startsWith("/api/v1/almacenamiento")
                || uri.startsWith("/api/v1/plantillas-campo")
                || uri.startsWith("/api/v1/catalogos")
                || uri.equals("/api/v1/scanner/auth")
                || uri.startsWith("/api/v1/scanner/eventos/");
    }
}
