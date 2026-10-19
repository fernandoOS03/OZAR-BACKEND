package com.zendov.eventos.core.security.services;

import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.shared.enums.ModuloEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio centralizado de gobernanza que sirve como la única fuente de verdad
 * para validar si un módulo está habilitado para un evento/tenant determinado.
 * Mantiene una caché en memoria thread-safe de 5 minutos con invalidación explícita (evict).
 */
@Slf4j
@Service
public class EventModuleCapabilityService {

    private static final long CACHE_TTL_MS = 5 * 60 * 1000L; // 5 minutos

    private final EventConfigurationRepository eventConfigurationRepository;
    private final EventoRepository eventoRepository;

    private final Map<UUID, CachedModuleConfig> cacheByEventoId = new ConcurrentHashMap<>();
    private final Map<String, CachedModuleConfig> cacheByTenantId = new ConcurrentHashMap<>();

    @Autowired
    public EventModuleCapabilityService(@Autowired(required = false) EventConfigurationRepository eventConfigurationRepository,
                                        @Autowired(required = false) EventoRepository eventoRepository) {
        this.eventConfigurationRepository = eventConfigurationRepository;
        this.eventoRepository = eventoRepository;
    }

    public EventModuleCapabilityService(EventConfigurationRepository eventConfigurationRepository) {
        this(eventConfigurationRepository, null);
    }

    public EventModuleCapabilityService(EventoRepository eventoRepository) {
        this(null, eventoRepository);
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
            long timestamp
    ) {
        public boolean isExpired(long ttlMs) {
            return System.currentTimeMillis() - timestamp > ttlMs;
        }

        public boolean isModuleEnabled(ModuloEnum modulo) {
            if (modulo == null) return false;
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
     * Invalida la caché asociada a un evento por su ID.
     */
    public void evict(UUID eventoId) {
        if (eventoId == null) {
            return;
        }
        CachedModuleConfig removed = cacheByEventoId.remove(eventoId);
        if (removed != null && removed.tenantId() != null) {
            cacheByTenantId.remove(removed.tenantId());
        } else {
            cacheByTenantId.entrySet().removeIf(e -> eventoId.equals(e.getValue().eventoId()));
        }
        log.debug("[EventModuleCapabilityService] Caché invalidada para evento ID: {}", eventoId);
    }

    /**
     * Invalida la caché asociada a un tenant por su identificador.
     */
    public void evictByTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        CachedModuleConfig removed = cacheByTenantId.remove(tenantId);
        if (removed != null && removed.eventoId() != null) {
            cacheByEventoId.remove(removed.eventoId());
        }
        log.debug("[EventModuleCapabilityService] Caché invalidada para tenant: {}", tenantId);
    }

    /**
     * Invalida toda la caché de configuraciones de eventos.
     */
    public void evictAll() {
        cacheByEventoId.clear();
        cacheByTenantId.clear();
        log.debug("[EventModuleCapabilityService] Toda la caché de módulos ha sido limpiada");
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

        CachedModuleConfig cached = cacheByEventoId.get(eventoId);
        if (cached != null && !cached.isExpired(CACHE_TTL_MS)) {
            return cached.isModuleEnabled(modulo);
        }

        // Consultar repositorio de configuraciones
        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoId(eventoId);
            if (optConfig.isPresent()) {
                CachedModuleConfig newConfig = fromConfiguration(optConfig.get());
                putInCache(newConfig);
                return newConfig.isModuleEnabled(modulo);
            }
        }

        // Fallback a EventoRepository si existe
        if (eventoRepository != null) {
            Optional<EventoEntity> evOpt = eventoRepository.findById(eventoId);
            if (evOpt.isPresent()) {
                EventoEntity evento = evOpt.get();
                if (evento.getConfiguration() != null) {
                    CachedModuleConfig newConfig = fromConfiguration(evento.getConfiguration());
                    putInCache(newConfig);
                    return newConfig.isModuleEnabled(modulo);
                }
                CachedModuleConfig newConfig = fromEntity(evento);
                putInCache(newConfig);
                return newConfig.isModuleEnabled(modulo);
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

        CachedModuleConfig cached = cacheByTenantId.get(tenantId);
        if (cached != null && !cached.isExpired(CACHE_TTL_MS)) {
            return cached.isModuleEnabled(modulo);
        }

        // Consultar repositorio de configuraciones
        if (eventConfigurationRepository != null) {
            Optional<EventConfiguration> optConfig = eventConfigurationRepository.findByEventoTenantId(tenantId);
            if (optConfig.isPresent()) {
                CachedModuleConfig newConfig = fromConfiguration(optConfig.get());
                putInCache(newConfig);
                return newConfig.isModuleEnabled(modulo);
            }
        }

        // Fallback a EventoRepository si existe
        if (eventoRepository != null) {
            Optional<EventoEntity> evOpt = eventoRepository.findByTenantId(tenantId);
            if (evOpt.isPresent()) {
                EventoEntity evento = evOpt.get();
                if (evento.getConfiguration() != null) {
                    CachedModuleConfig newConfig = fromConfiguration(evento.getConfiguration());
                    putInCache(newConfig);
                    return newConfig.isModuleEnabled(modulo);
                }
                CachedModuleConfig newConfig = fromEntity(evento);
                putInCache(newConfig);
                return newConfig.isModuleEnabled(modulo);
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

        if (evento.getId() != null) {
            CachedModuleConfig cached = cacheByEventoId.get(evento.getId());
            if (cached != null && !cached.isExpired(CACHE_TTL_MS)) {
                return cached.isModuleEnabled(modulo);
            }
        }

        if (evento.getConfiguration() != null) {
            CachedModuleConfig config = fromConfiguration(evento.getConfiguration());
            putInCache(config);
            return config.isModuleEnabled(modulo);
        }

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

    private void putInCache(CachedModuleConfig config) {
        if (config == null) return;
        if (config.eventoId() != null) {
            cacheByEventoId.put(config.eventoId(), config);
        }
        if (config.tenantId() != null) {
            cacheByTenantId.put(config.tenantId(), config);
        }
    }

    private CachedModuleConfig fromConfiguration(EventConfiguration config) {
        if (config == null) return null;
        UUID evId = config.getEvento() != null ? config.getEvento().getId() : null;
        String tId = config.getEvento() != null ? config.getEvento().getTenantId() : null;
        return new CachedModuleConfig(
                evId,
                tId,
                config.isPagosActivo(),
                config.isViajesActivo(),
                config.isHotelesActivo(),
                config.isGruposActivo(),
                config.isFotochecksActivo(),
                config.isBoletosActivo(),
                config.isNotificacionesActivo(),
                System.currentTimeMillis()
        );
    }

    private CachedModuleConfig fromEntity(EventoEntity evento) {
        if (evento == null) return null;
        return new CachedModuleConfig(
                evento.getId(),
                evento.getTenantId(),
                evento.isRequierePagos(),
                evento.isRequiereViajes(),
                evento.isRequiereHoteles(),
                evento.isRequiereGrupos(),
                evento.isRequiereFotochecks(),
                evento.isRequiereBoletos(),
                evento.isRequiereNotificaciones(),
                System.currentTimeMillis()
        );
    }

    /**
     * Determina si la petición actual pertenece a un usuario con rol SUPER_ADMIN.
     * Este permiso no debe omitir la capacidad del módulo del evento.
     */
    public boolean isSuperAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SUPER_ADMIN")
                        || a.getAuthority().equals("SUPER_ADMIN"));
    }
}
