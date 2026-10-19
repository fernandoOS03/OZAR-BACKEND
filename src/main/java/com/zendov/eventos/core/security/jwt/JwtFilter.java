package com.zendov.eventos.core.security.jwt;

import java.io.IOException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.core.security.CustomUserDetails;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtFilter extends OncePerRequestFilter {

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = null;
        String encabezadoAutorizacion = request.getHeader("Authorization");

        if (encabezadoAutorizacion != null && encabezadoAutorizacion.startsWith("Bearer ")) {
            token = encabezadoAutorizacion.substring(7).trim();
        } else if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if ("ozar_token".equals(cookie.getName())) {
                    token = cookie.getValue();
                    break;
                }
            }
        }

        if (token != null) {
            try {
                Claims datos = jwtUtil.obtenerDatos(token);
                String sub = datos.getSubject();
                String rol = datos.get("rol", String.class);
                String tenantId = datos.get("tenant_id", String.class);
                if (tenantId == null || tenantId.isBlank()) {
                    tenantId = datos.get("tenantId", String.class);
                }

                String uri = request.getRequestURI();
                if (tenantId != null && !tenantId.isBlank()) {
                    if (uri.startsWith("/api/v1/scanner/") || uri.startsWith("/api/v1/sync/") || uri.startsWith("/sync/")) {
                        TenantContext.setCurrentTenant(tenantId);
                    }
                }

                if (sub != null) {
                    if ("STAFF_SCANNER".equals(rol) || "SCANNER".equals(rol)) {
                        String doc = datos.get("documento", String.class);
                        String principalName = (doc != null && !doc.isBlank()) ? doc : sub;
                        UUID staffId = null;
                        try {
                            staffId = UUID.fromString(sub);
                        } catch (Exception ignored) {
                        }

                        CustomUserDetails userDetails = new CustomUserDetails(
                                staffId,
                                principalName,
                                "ROLE_STAFF_SCANNER"
                        );
                        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                                userDetails, null, userDetails.getAuthorities()
                        );
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    } else {
                        String usuarioIdTexto = datos.get("userId", String.class);
                        UUID usuarioId = usuarioIdTexto != null ? UUID.fromString(usuarioIdTexto) : null;

                        CustomUserDetails detallesUsuario = new CustomUserDetails(usuarioId, sub);

                        UsernamePasswordAuthenticationToken autenticacion = new UsernamePasswordAuthenticationToken(
                                detallesUsuario, null, detallesUsuario.getAuthorities());
                        SecurityContextHolder.getContext().setAuthentication(autenticacion);
                    }
                }
            } catch (Exception e) {
                // Si falla la validación del token, no se establece la autenticación.
            }
        }
        filterChain.doFilter(request, response);
    }
}
