package com.goodNews.genesis.core.security.services;

import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.shared.enums.ModuloEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Servicio centralizado de gobernanza que sirve como la única fuente de verdad
 * para validar si un módulo está habilitado para un evento/tenant determinado.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventModuleCapabilityService {

    private final EventoRepository eventoRepository;

    /**
     * Evalúa si un módulo está habilitado para el tenant activo en el contexto HTTP actual.
     */
    public boolean isCurrentTenantModuleEnabled(ModuloEnum modulo) {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            // En contexto global/public, asumimos habilitado
            return true;
        }

        // Si el usuario autenticado es SUPER_ADMIN, se permite el acceso a la configuración
        if (isSuperAdmin()) {
            log.debug("[ModuleCapability] Acceso concedido al SUPER_ADMIN para el módulo '{}' en tenant '{}'", modulo, tenantId);
            return true;
        }

        return isModuleEnabledForTenant(tenantId, modulo);
    }

    /**
     * Evalúa si un módulo está habilitado para un evento por su ID.
     */
    public boolean isModuleEnabled(UUID eventoId, ModuloEnum modulo) {
        if (eventoId == null || modulo == null) {
            return false;
        }
        Optional<EventoEntity> evOpt = eventoRepository.findById(eventoId);
        return evOpt.map(evento -> isModuleEnabledForEntity(evento, modulo)).orElse(false);
    }

    /**
     * Evalúa si un módulo está habilitado para un tenant por su tenantId.
     */
    public boolean isModuleEnabledForTenant(String tenantId, ModuloEnum modulo) {
        if (tenantId == null || tenantId.isBlank() || modulo == null) {
            return false;
        }
        Optional<EventoEntity> evOpt = eventoRepository.findByTenantId(tenantId);
        return evOpt.map(evento -> isModuleEnabledForEntity(evento, modulo)).orElse(false);
    }

    /**
     * Revisa la bandera booleana correspondiente en la entidad del evento.
     */
    public boolean isModuleEnabledForEntity(EventoEntity evento, ModuloEnum modulo) {
        if (evento == null || modulo == null) {
            return false;
        }
        return switch (modulo) {
            case PAGOS -> evento.isRequierePagos();
            case GRUPOS -> evento.isRequiereGrupos();
            case HOSPEDAJE -> evento.isRequiereHoteles();
            case VIAJES -> evento.isRequiereViajes();
            case BOLETOS -> evento.isRequiereBoletos();
            case CORREOS -> evento.isRequiereCorreos();
            case FOTOCHECKS -> evento.isRequiereFotochecks();
        };
    }

    /**
     * Determina si la petición actual pertenece a un usuario con rol SUPER_ADMIN.
     */
    public boolean isSuperAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SUPER_ADMIN")
                        || a.getAuthority().equals("SUPER_ADMIN")
                        || a.getAuthority().equals("ROLE_ADMIN"));
    }
}
