package com.zendov.core.security.services;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMetadataCacheService;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.shared.enums.ModuloEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Servicio centralizado de gobernanza que sirve como la única fuente de verdad
 * para validar si un módulo está habilitado para un evento/tenant determinado.
 * Delega directamente en TenantMetadataCacheService como Fuente Única de Verdad (SSoT)
 * con caché Caffeine. Mantiene fallback limpio a repositorios cuando se ejecuta fuera de contexto Spring.
 */
@Slf4j
@Service
public class EventModuleCapabilityService {

    private final EventConfigurationRepository eventConfigurationRepository;
    private final EventoRepository eventoRepository;
    private final TenantMetadataCacheService tenantMetadataCacheService;

    @Autowired
    public EventModuleCapabilityService(
            @Autowired(required = false) EventConfigurationRepository eventConfigurationRepository,
            @Autowired(required = false) EventoRepository eventoRepository,
            @Autowired(required = false) @Lazy TenantMetadataCacheService tenantMetadataCacheService) {
        this.eventConfigurationRepository = eventConfigurationRepository;
        this.eventoRepository = eventoRepository;
        this.tenantMetadataCacheService = tenantMetadataCacheService;
    }

    public EventModuleCapabilityService(
            EventConfigurationRepository eventConfigurationRepository,
            EventoRepository eventoRepository) {
        this(eventConfigurationRepository, eventoRepository, null);
    }

    public EventModuleCapabilityService(EventConfigurationRepository eventConfigurationRepository) {
        this(eventConfigurationRepository, null, null);
    }

    public EventModuleCapabilityService(EventoRepository eventoRepository) {
        this(null, eventoRepository, null);
    }

    public EventModuleCapabilityService(TenantMetadataCacheService tenantMetadataCacheService) {
        this(null, null, tenantMetadataCacheService);
    }

    public record CachedModuleConfig(
            UUID eventoId,
            String tenantId,
            boolean pagosActivo,
            boolean viajesActivo,
            boolean hotelesActivo,
            boolean gruposActivo,
            boolean fotochecksActivo,
            boolean boletosActivo,
            boolean notificacionesActivo,
            long timestamp) {
        public boolean isExpired(long ttlMs) {
            return false;
        }

        public boolean isModuleEnabled(ModuloEnum modulo) {
            if (modulo == null)
                return false;
            return switch (modulo) {
                case PAGOS -> pagosActivo;
                case GRUPOS -> gruposActivo;
                case HOSPEDAJE -> hotelesActivo;
                case VIAJES -> viajesActivo;
                case BOLETOS -> boletosActivo;
                case CORREOS, NOTIFICACIONES -> notificacionesActivo;
                case FOTOCHECKS -> fotochecksActivo;
            };
        }
    }

    /**
     * Invalida la caché asociada a un evento por su ID delegando en TenantMetadataCacheService.
     */
    public void evict(UUID eventoId) {
        if (eventoId == null) {
            return;
        }
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evict(eventoId);
        }
        log.debug("[EventModuleCapabilityService] Caché invalidada para evento ID: {}", eventoId);
    }

    /**
     * Invalida la caché asociada a un tenant por su identificador delegando en TenantMetadataCacheService.
     */
    public void evictByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evictByTenant(tenantId);
        }
        log.debug("[EventModuleCapabilityService] Caché invalidada para tenant: {}", tenantId);
    }

    /**
     * Invalida toda la caché delegando en TenantMetadataCacheService.
     */
    public void evictAll() {
        if (tenantMetadataCacheService != null) {
            tenantMetadataCacheService.evictAll();
        }
        log.debug("[EventModuleCapabilityService] Toda la caché de módulos ha sido limpiada");
    }

    /**
     * Evalúa si un módulo está habilitado para el tenant activo en el contexto HTTP
     * actual.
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
            try {
                return tenantMetadataCacheService.getTenantMetadata(eventoId.toString())
                        .map(m -> m.isModuleEnabled(modulo))
                        .orElse(false);
            } catch (Exception e) {
                log.warn("[EventModuleCapabilityService] Fallo al consultar TenantMetadataCacheService, usando fallback: {}", e.getMessage());
            }
        }

        // Fallback a repositorio de configuraciones
        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoId(eventoId);
            if (optConfig.isPresent()) {
                return isEnabledInConfig(optConfig.get(), modulo);
            }
        }

        // Fallback a EventoRepository si existe
        if (eventoRepository != null) {
            Optional<EventoEntity> evOpt = eventoRepository.findById(eventoId);
            if (evOpt.isPresent()) {
                EventoEntity evento = evOpt.get();
                if (evento.getConfiguration() != null) {
                    return isEnabledInConfig(evento.getConfiguration(), modulo);
                }
                return isEnabledInEntity(evento, modulo);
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
            try {
                return tenantMetadataCacheService.getTenantMetadata(tenantId)
                        .map(m -> m.isModuleEnabled(modulo))
                        .orElse(false);
            } catch (Exception e) {
                log.warn("[EventModuleCapabilityService] Fallo al consultar TenantMetadataCacheService, usando fallback: {}", e.getMessage());
            }
        }

        // Fallback a repositorio de configuraciones
        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoTenantId(tenantId);
            if (optConfig.isPresent()) {
                return isEnabledInConfig(optConfig.get(), modulo);
            }
        }

        // Fallback a EventoRepository si existe
        if (eventoRepository != null) {
            Optional<EventoEntity> evOpt = eventoRepository.findByTenantId(tenantId);
            if (evOpt.isPresent()) {
                EventoEntity evento = evOpt.get();
                if (evento.getConfiguration() != null) {
                    return isEnabledInConfig(evento.getConfiguration(), modulo);
                }
                return isEnabledInEntity(evento, modulo);
            }
        }

        return false;
    }

    /**
     * Revisa la bandera booleana correspondiente en la entidad del evento o su
     * configuración.
     */
    public boolean isModuleEnabledForEntity(EventoEntity evento, ModuloEnum modulo) {
        if (evento == null || modulo == null) {
            return false;
        }

        if (evento.getConfiguration() != null) {
            return isEnabledInConfig(evento.getConfiguration(), modulo);
        }

        if (evento.getId() != null) {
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
        };
    }
}
