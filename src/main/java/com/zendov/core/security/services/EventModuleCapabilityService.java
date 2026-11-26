package com.zendov.core.security.services;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.shared.enums.ModuloEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Servicio centralizado de gobernanza que sirve como la única fuente de verdad
 * para validar si un módulo está habilitado para un evento/tenant determinado.
 * Delega directamente en TenantMetadataCacheService como Fuente Única de Verdad (SSoT)
 * con caché Caffeine.
 */
@Slf4j
@Service
public class EventModuleCapabilityService {

    private final TenantMetadataCacheService tenantMetadataCacheService;
    private final com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository;
    private final com.zendov.modulos.eventos.repositories.EventoRepository eventoRepository;

    @Autowired
    public EventModuleCapabilityService(@Lazy TenantMetadataCacheService tenantMetadataCacheService) {
        this.tenantMetadataCacheService = Objects.requireNonNull(tenantMetadataCacheService, "tenantMetadataCacheService no puede ser null");
        this.eventConfigurationRepository = null;
        this.eventoRepository = null;
    }

    public EventModuleCapabilityService(
            com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository,
            com.zendov.modulos.eventos.repositories.EventoRepository eventoRepository,
            TenantMetadataCacheService tenantMetadataCacheService) {
        this.tenantMetadataCacheService = tenantMetadataCacheService;
        this.eventConfigurationRepository = eventConfigurationRepository;
        this.eventoRepository = eventoRepository;
    }

    public EventModuleCapabilityService(
            com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository,
            com.zendov.modulos.eventos.repositories.EventoRepository eventoRepository) {
        this(eventConfigurationRepository, eventoRepository, null);
    }

    public EventModuleCapabilityService(
            com.zendov.modulos.eventos.repositories.EventoRepository eventoRepository) {
        this(null, eventoRepository, null);
    }

    /**
     * Invalida la caché asociada a un evento por su ID delegando en TenantMetadataCacheService.
     */
    public void evict(UUID eventoId) {
        if (eventoId == null || tenantMetadataCacheService == null) {
            return;
        }
        tenantMetadataCacheService.evict(eventoId);
        log.debug("[EventModuleCapabilityService] Caché invalidada para evento ID: {}", eventoId);
    }

    /**
     * Invalida la caché asociada a un tenant por su identificador delegando en TenantMetadataCacheService.
     */
    public void evictByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank() || tenantMetadataCacheService == null) {
            return;
        }
        tenantMetadataCacheService.evictByTenant(tenantId);
        log.debug("[EventModuleCapabilityService] Caché invalidada para tenant: {}", tenantId);
    }

    /**
     * Invalida toda la caché delegando en TenantMetadataCacheService.
     */
    public void evictAll() {
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evictAll();
            log.debug("[EventModuleCapabilityService] Toda la caché de módulos ha sido limpiada");
        }
    }

    /**
     * Evalúa si un módulo está habilitado para el tenant activo en el contexto HTTP actual.
     */
    public boolean isCurrentTenantModuleEnabled(ModuloEnum modulo) {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId == null || tenantId.isBlank() || TenantContext.DEFAULT_TENANT.equalsIgnoreCase(tenantId)) {
            // En contexto global/public, asumimos habilitado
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

        if (tenantMetadataCacheService != null) {
            return tenantMetadataCacheService.getTenantMetadata(eventoId.toString())
                    .map(m -> m.isModuleEnabled(modulo))
                    .orElse(false);
        }

        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoId(eventoId);
            if (optConfig.isPresent()) {
                return isEnabledInConfig(optConfig.get(), modulo);
            }
        }

        if (eventoRepository != null) {
            Optional<EventoEntity> optEvento = eventoRepository.findById(eventoId);
            if (optEvento.isPresent()) {
                return isModuleEnabledForEntity(optEvento.get(), modulo);
            }
        }

        return false;
    }

    /**
     * Evalúa si un módulo está habilitado para un tenant por su tenantId.
     */
    public boolean isModuleEnabledForTenant(String tenantId, ModuloEnum modulo) {
        if (tenantId == null || tenantId.isBlank() || modulo == null) {
            return false;
        }

        if (tenantMetadataCacheService != null) {
            return tenantMetadataCacheService.getTenantMetadata(tenantId)
                    .map(m -> m.isModuleEnabled(modulo))
                    .orElse(false);
        }

        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoTenantId(tenantId);
            if (optConfig.isPresent()) {
                return isEnabledInConfig(optConfig.get(), modulo);
            }
        }

        if (eventoRepository != null) {
            Optional<EventoEntity> optEvento = eventoRepository.findByTenantId(tenantId);
            if (optEvento.isPresent()) {
                return isModuleEnabledForEntity(optEvento.get(), modulo);
            }
        }

        return false;
    }

    /**
     * Revisa la bandera booleana correspondiente en la entidad del evento o su configuración.
     */
    public boolean isModuleEnabledForEntity(EventoEntity evento, ModuloEnum modulo) {
        if (evento == null || modulo == null) {
            return false;
        }

        if (evento.getConfiguration() != null) {
            return isEnabledInConfig(evento.getConfiguration(), modulo);
        }

        if (evento.getId() != null && tenantMetadataCacheService != null) {
            return isModuleEnabled(evento.getId(), modulo);
        }

        return isEnabledInEntity(evento, modulo);
    }

    private boolean isEnabledInConfig(EventConfiguration config, ModuloEnum modulo) {
        if (config == null || modulo == null) return false;
        return switch (modulo) {
            case PAGOS -> config.isPagosActivo();
            case GRUPOS -> config.isGruposActivo();
            case HOSPEDAJE -> config.isHotelesActivo();
            case VIAJES -> config.isViajesActivo();
            case BOLETOS -> config.isBoletosActivo();
            case CORREOS, NOTIFICACIONES -> config.isNotificacionesActivo();
            case FOTOCHECKS -> config.isFotochecksActivo();
            case CHECKIN -> config.isCheckinActivo();
        };
    }

    private boolean isEnabledInEntity(EventoEntity evento, ModuloEnum modulo) {
        if (evento == null || modulo == null) return false;
        return switch (modulo) {
            case PAGOS -> evento.isRequierePagos();
            case GRUPOS -> evento.isRequiereGrupos();
            case HOSPEDAJE -> evento.isRequiereHoteles();
            case VIAJES -> evento.isRequiereViajes();
            case BOLETOS -> evento.isRequiereBoletos();
            case CORREOS, NOTIFICACIONES -> evento.isRequiereNotificaciones();
            case FOTOCHECKS -> evento.isRequiereFotochecks();
            case CHECKIN -> evento.isRequiereCheckin();
        };
    }
}
