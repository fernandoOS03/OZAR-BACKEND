package com.zendov.core.security.jwt;

import java.io.IOException;
import java.sql.SQLException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.zendov.core.security.CustomUserDetails;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * Filtro JWT responsable de extraer y validar credenciales de autorización (AUTH-04, AUTH-06, AUTH-09, M-16, B-01).
 * Valida la firma del token, claims de emisor/audiencia, denylist de revocación, versión de token y asigna authorities.
 * Ante tokens expirados, revocados o inválidos deja el contexto anónimo para que Spring Security permita rutas públicas (B-01)
 * o aplique 401 mediante AuthenticationEntryPoint en rutas protegidas.
 */
@Slf4j
@Component
public class JwtFilter extends OncePerRequestFilter {

    public static final String ATTR_AUTH_SOURCE = "zendov.auth.source";
    public static final String AUTH_SOURCE_BEARER = "BEARER";
    public static final String AUTH_SOURCE_COOKIE = "COOKIE";

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private JwtDenylistService jwtDenylistService;

    @Autowired(required = false)
    private UserSessionService userSessionService;

    @org.springframework.beans.factory.annotation.Value("${app.cookie.name:${COOKIE_NAME:zendov_token}}")
    private String cookieName = "zendov_token";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = null;
        String authSource = null;
        String encabezadoAutorizacion = request.getHeader("Authorization");

        if (encabezadoAutorizacion != null && encabezadoAutorizacion.startsWith("Bearer ")) {
            token = encabezadoAutorizacion.substring(7).trim();
            if (!token.isBlank()) {
                authSource = AUTH_SOURCE_BEARER;
            }
        } else if (request.getCookies() != null) {
            String resolvedCookieName = (cookieName != null && !cookieName.isBlank()) ? cookieName : "zendov_token";
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if (resolvedCookieName.equals(cookie.getName())) {
                    token = cookie.getValue();
                    if (token != null && !token.isBlank()) {
                        authSource = AUTH_SOURCE_COOKIE;
                    }
                    break;
                }
            }
        }

        if (token == null || token.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        if (authSource != null) {
            request.setAttribute(ATTR_AUTH_SOURCE, authSource);
        }

        try {
            Claims datos = jwtUtil.obtenerDatos(token);
            String jti = datos.getId();

            // 1. Verificación de revocación en denylist (AUTH-06, M-16, B-01)
            if (jti != null && jwtDenylistService.isRevoked(jti)) {
                log.warn("[JwtFilter] Acceso denegado: Token revocado jti={}", jti);
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            String sub = datos.getSubject();
            String tokenType = datos.get("token_type", String.class);
            if (tokenType == null || tokenType.isBlank()) {
                String rol = datos.get("rol", String.class);
                tokenType = ("STAFF_SCANNER".equalsIgnoreCase(rol) || "SCANNER".equalsIgnoreCase(rol))
                        ? CustomUserDetails.TOKEN_TYPE_STAFF
                        : CustomUserDetails.TOKEN_TYPE_USER;
            }

            String tenantId = datos.get("tenant_id", String.class);
            if (tenantId == null || tenantId.isBlank()) {
                tenantId = datos.get("tenantId", String.class);
            }

            String eventoIdStr = datos.get("evento_id", String.class);
            if (eventoIdStr == null || eventoIdStr.isBlank()) {
                eventoIdStr = datos.get("eventoId", String.class);
            }
            UUID eventoId = null;
            if (eventoIdStr != null && !eventoIdStr.isBlank()) {
                try {
                    eventoId = UUID.fromString(eventoIdStr.trim());
                } catch (Exception ignored) {
                }
            }

            if (sub != null) {
                if (CustomUserDetails.TOKEN_TYPE_STAFF.equalsIgnoreCase(tokenType)) {
                    UUID staffId = null;
                    try {
                        staffId = UUID.fromString(sub);
                    } catch (Exception ignored) {
                    }

                    Integer sv = datos.get("sv", Integer.class);
                    if (userSessionService != null && staffId != null && !userSessionService.isStaffTokenVersionValid(staffId, sv)) {
                        log.warn("[JwtFilter] Acceso denegado: Token de staff revocado o versión obsoleta para staffId={}", staffId);
                        SecurityContextHolder.clearContext();
                        filterChain.doFilter(request, response);
                        return;
                    }

                    CustomUserDetails userDetails = new CustomUserDetails(
                            staffId,
                            sub,
                            CustomUserDetails.TOKEN_TYPE_STAFF,
                            eventoId,
                            tenantId != null ? tenantId.trim() : null);

                    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
                    SecurityContextHolder.getContext().setAuthentication(auth);
                } else {
                    String usuarioIdTexto = datos.get("userId", String.class);
                    if (usuarioIdTexto == null && sub != null) {
                        try {
                            UUID.fromString(sub.trim());
                            usuarioIdTexto = sub.trim();
                        } catch (Exception ignored) {
                        }
                    }
                    UUID usuarioId = null;
                    if (usuarioIdTexto != null && !usuarioIdTexto.isBlank()) {
                        try {
                            usuarioId = UUID.fromString(usuarioIdTexto.trim());
                        } catch (Exception ignored) {
                        }
                    }

                    // 2. Control de versión de token por cambio de credenciales (M-16)
                    Integer tv = datos.get("tv", Integer.class);
                    if (userSessionService != null && usuarioId != null && !userSessionService.isTokenVersionValid(usuarioId, tv)) {
                        log.warn("[JwtFilter] Acceso denegado: Versión de token obsoleta para userId={}", usuarioId);
                        SecurityContextHolder.clearContext();
                        filterChain.doFilter(request, response);
                        return;
                    }

                    CustomUserDetails detallesUsuario = new CustomUserDetails(
                            usuarioId,
                            sub,
                            CustomUserDetails.TOKEN_TYPE_USER);

                    UsernamePasswordAuthenticationToken autenticacion = new UsernamePasswordAuthenticationToken(
                            detallesUsuario, null, detallesUsuario.getAuthorities());
                    SecurityContextHolder.getContext().setAuthentication(autenticacion);
                }
            }
        } catch (DataAccessException e) {
            log.error("[JwtFilter] Fallo de conexión JDBC al validar token: {}", e.getMessage(), e);
            SecurityContextHolder.clearContext();
            sendServiceUnavailableResponse(response);
            return;
        } catch (JwtException | IllegalArgumentException e) {
            // Registro WARN sin imprimir el token recibido (AUTH-09, B-01)
            log.warn("[JwtFilter] Fallo en la validación o firma del token JWT: {}", e.getMessage());
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        } catch (Exception e) {
            if (isDatabaseException(e)) {
                log.error("[JwtFilter] Fallo de conexión JDBC al validar token: {}", e.getMessage(), e);
                SecurityContextHolder.clearContext();
                sendServiceUnavailableResponse(response);
                return;
            } else {
                log.warn("[JwtFilter] Error no esperado procesando el token JWT: {}", e.getMessage());
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private void sendServiceUnavailableResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", "3");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":503,\"code\":\"DATABASE_UNAVAILABLE\",\"message\":\"El servidor está experimentando alta carga temporal. Intenta nuevamente en unos segundos.\"}");
    }

    private boolean isDatabaseException(Throwable t) {
        Throwable current = t;
        while (current != null) {
            if (current instanceof DataAccessException || current instanceof SQLException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
