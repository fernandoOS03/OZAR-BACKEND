package com.zendov.core.security.jwt;

import java.io.IOException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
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
 * Filtro JWT responsable de extraer y validar credenciales de autorización (AUTH-04, AUTH-06, AUTH-09).
 * Valida la firma del token, claims de emisor/audiencia, denylist de revocación y asigna authorities.
 */
@Slf4j
@Component
public class JwtFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private JwtDenylistService jwtDenylistService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = null;
        String encabezadoAutorizacion = request.getHeader("Authorization");

        if (encabezadoAutorizacion != null && encabezadoAutorizacion.startsWith("Bearer ")) {
            token = encabezadoAutorizacion.substring(7).trim();
        } else if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if ("zendov_token".equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }

        if (token != null && !token.isBlank()) {
            try {
                Claims datos = jwtUtil.obtenerDatos(token);
                String jti = datos.getId();

                // 1. Verificación de revocación en denylist (AUTH-06)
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

                        CustomUserDetails detallesUsuario = new CustomUserDetails(
                                usuarioId,
                                sub,
                                CustomUserDetails.TOKEN_TYPE_USER);

                        UsernamePasswordAuthenticationToken autenticacion = new UsernamePasswordAuthenticationToken(
                                detallesUsuario, null, detallesUsuario.getAuthorities());
                        SecurityContextHolder.getContext().setAuthentication(autenticacion);
                    }
                }
            } catch (JwtException e) {
                // Registro WARN sin imprimir el token recibido (AUTH-09)
                log.warn("[JwtFilter] Fallo en la validación o firma del token JWT: {}", e.getMessage());
                SecurityContextHolder.clearContext();
            } catch (Exception e) {
                log.warn("[JwtFilter] Error no esperado procesando el token JWT: {}", e.getMessage());
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
