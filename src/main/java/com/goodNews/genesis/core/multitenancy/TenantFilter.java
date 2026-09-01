package com.goodNews.genesis.core.multitenancy;

import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Filtro HTTP que resuelve el tenant del request a partir del encabezado {@code X-Tenant-ID}.
 *
 * <p><strong>Mejora de seguridad:</strong> El tenantId recibido se valida contra la
 * tabla de eventos en el esquema público. Si el tenant no existe en la BD, se
 * rechaza la petición con 403 Forbidden, previniendo el acceso a schemas de otras
 * organizaciones (Tenant Spoofing).
 *
 * <p>Si no se envía el encabezado, se asume el tenant por defecto ("public"),
 * que no tiene acceso a datos de ningún evento real.
 */
@Component
@RequiredArgsConstructor
public class TenantFilter extends OncePerRequestFilter {

    private static final String TENANT_HEADER = "X-Tenant-ID";

    private final EventoRepository eventoRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String tenantId = request.getHeader(TENANT_HEADER);

        if (tenantId != null && !tenantId.trim().isEmpty()) {
            tenantId = tenantId.trim();

            // Validar que el tenant existe y está activo en la tabla de eventos
            boolean tenantValido = eventoRepository.existsByTenantIdAndActivoTrue(tenantId);

            if (!tenantValido) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(
                    "{\"error\": \"Tenant inválido o inactivo: " + tenantId + "\"}"
                );
                return;
            }

            TenantContext.setCurrentTenant(tenantId);
        } else {
            TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
