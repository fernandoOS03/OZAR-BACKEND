package com.zendov.core.multitenancy;

import com.zendov.core.config.CacheConfig;
import com.zendov.shared.enums.ModuloEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio centralizado de metadata de tenants y módulos con caché Caffeine.
 * Elimina las consultas repetitivas a public.eventos y public.event_configurations
 * en cada petición HTTP dentro de TenantFilter, TenantOwnershipGuard y ModuleGuardAspect.
 */
@Slf4j
@Service
public class TenantMetadataCacheService {

    private final JdbcTemplate jdbcTemplate;
    private final CacheManager cacheManager;

    // Mapeo inverso para invalidar en cascada todas las variantes de claves (UUID, slug, tenant_id)
    private final Map<String, Set<String>> keyAliases = new ConcurrentHashMap<>();

    public record TenantMetadata(
            UUID eventoId,
            String tenantId,
            String slug,
            UUID organizadorId,
            boolean activo,
            boolean pagosActivo,
            boolean viajesActivo,
            boolean hotelesActivo,
            boolean gruposActivo,
            boolean boletosActivo,
            boolean fotochecksActivo,
            boolean notificacionesActivo,
            Set<ModuloEnum> activeModules) {

        // Constructor para retrocompatibilidad con llamadas existentes
        public TenantMetadata(
                UUID eventoId,
                String tenantId,
                String slug,
                UUID organizadorId,
                boolean activo,
                Set<ModuloEnum> activeModules) {
            this(
                    eventoId,
                    tenantId,
                    slug,
                    organizadorId,
                    activo,
                    activeModules != null && activeModules.contains(ModuloEnum.PAGOS),
                    activeModules != null && activeModules.contains(ModuloEnum.VIAJES),
                    activeModules != null && activeModules.contains(ModuloEnum.HOSPEDAJE),
                    activeModules != null && activeModules.contains(ModuloEnum.GRUPOS),
                    activeModules != null && activeModules.contains(ModuloEnum.BOLETOS),
                    activeModules != null && activeModules.contains(ModuloEnum.FOTOCHECKS),
                    activeModules != null && (activeModules.contains(ModuloEnum.NOTIFICACIONES) || activeModules.contains(ModuloEnum.CORREOS)),
                    activeModules != null ? activeModules : Collections.emptySet()
            );
        }

        // Retrocompatibilidad con código existente
        public String schemaName() {
            return tenantId;
        }

        public UUID ownerId() {
            return organizadorId;
        }

        public boolean isModuleEnabled(ModuloEnum modulo) {
            if (modulo == null) {
                return false;
            }
            if (activeModules != null && !activeModules.isEmpty()) {
                if (modulo == ModuloEnum.CORREOS) {
                    return activeModules.contains(ModuloEnum.NOTIFICACIONES) || activeModules.contains(ModuloEnum.CORREOS);
                }
                return activeModules.contains(modulo);
            }
            return switch (modulo) {
                case PAGOS -> pagosActivo;
                case VIAJES -> viajesActivo;
                case HOSPEDAJE -> hotelesActivo;
                case GRUPOS -> gruposActivo;
                case BOLETOS -> boletosActivo;
                case FOTOCHECKS -> fotochecksActivo;
                case NOTIFICACIONES, CORREOS -> notificacionesActivo;
            };
        }

        public boolean isModuleEnabled(String moduloName) {
            if (moduloName == null) {
                return false;
            }
            try {
                return isModuleEnabled(ModuloEnum.valueOf(moduloName.toUpperCase().trim()));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
    }

    public TenantMetadataCacheService(JdbcTemplate jdbcTemplate, CacheManager cacheManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.cacheManager = cacheManager;
    }

    /**
     * Consulta y cachea la metadata del tenant utilizando una sola query SQL optimizada.
     * Retorna Optional.empty() si el tenant/evento no existe.
     */
    @Cacheable(value = CacheConfig.TENANT_METADATA_CACHE, key = "#tenantIdentifier", unless = "#result == null")
    public Optional<TenantMetadata> getTenantMetadata(String tenantIdentifier) {
        if (tenantIdentifier == null || tenantIdentifier.isBlank()) {
            return Optional.empty();
        }

        String cleanIdentifier = tenantIdentifier.trim();

        // Consulta en caché programática previa para soportar llamadas directas o sin proxy (0ms RTT)
        Cache cache = cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE);
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cleanIdentifier);
            if (wrapper != null) {
                Object cachedVal = wrapper.get();
                if (cachedVal instanceof Optional<?> opt) {
                    @SuppressWarnings("unchecked")
                    Optional<TenantMetadata> casted = (Optional<TenantMetadata>) opt;
                    return casted;
                } else if (cachedVal instanceof TenantMetadata tm) {
                    return Optional.of(tm);
                }
            }
        }

        String slugFallback = null;
        if (cleanIdentifier.startsWith("evt_")) {
            slugFallback = cleanIdentifier.substring(4).replace('_', '-');
        }

        String sql = """
            SELECT e.id AS evento_id,
                   e.tenant_id,
                   e.slug,
                   e.organizador_id,
                   e.activo,
                   ec.pagos_activo,
                   ec.viajes_activo,
                   ec.hoteles_activo,
                   ec.grupos_activo,
                   ec.fotochecks_activo,
                   ec.boletos_activo,
                   ec.notificaciones_activo
            FROM public.eventos e
            LEFT JOIN public.event_configurations ec ON ec.evento_id = e.id
            WHERE (e.tenant_id = ? OR CAST(e.id AS text) = ? OR e.slug = ? OR e.slug = ?)
            ORDER BY e.activo DESC
            LIMIT 1
            """;

        try {
            TenantMetadata metadata = jdbcTemplate.queryForObject(
                    sql,
                    (rs, rowNum) -> {
                        UUID eventoId = rs.getObject("evento_id", UUID.class);
                        String tenantId = rs.getString("tenant_id");
                        String slug = rs.getString("slug");
                        UUID organizadorId = rs.getObject("organizador_id", UUID.class);
                        boolean activo = rs.getBoolean("activo");

                        boolean hasConfig = rs.getObject("pagos_activo") != null;
                        boolean pagosActivo = !hasConfig || rs.getBoolean("pagos_activo");
                        boolean viajesActivo = !hasConfig || rs.getBoolean("viajes_activo");
                        boolean hotelesActivo = !hasConfig || rs.getBoolean("hoteles_activo");
                        boolean gruposActivo = !hasConfig || rs.getBoolean("grupos_activo");
                        boolean fotochecksActivo = !hasConfig || rs.getBoolean("fotochecks_activo");
                        boolean boletosActivo = !hasConfig || rs.getBoolean("boletos_activo");
                        boolean notificacionesActivo = !hasConfig || rs.getBoolean("notificaciones_activo");

                        Set<ModuloEnum> modulos = EnumSet.noneOf(ModuloEnum.class);
                        if (pagosActivo) modulos.add(ModuloEnum.PAGOS);
                        if (viajesActivo) modulos.add(ModuloEnum.VIAJES);
                        if (hotelesActivo) modulos.add(ModuloEnum.HOSPEDAJE);
                        if (gruposActivo) modulos.add(ModuloEnum.GRUPOS);
                        if (fotochecksActivo) modulos.add(ModuloEnum.FOTOCHECKS);
                        if (boletosActivo) modulos.add(ModuloEnum.BOLETOS);
                        if (notificacionesActivo) {
                            modulos.add(ModuloEnum.NOTIFICACIONES);
                            modulos.add(ModuloEnum.CORREOS);
                        }

                        return new TenantMetadata(
                                eventoId,
                                tenantId,
                                slug,
                                organizadorId,
                                activo,
                                pagosActivo,
                                viajesActivo,
                                hotelesActivo,
                                gruposActivo,
                                boletosActivo,
                                fotochecksActivo,
                                notificacionesActivo,
                                Collections.unmodifiableSet(modulos)
                        );
                    },
                    cleanIdentifier, cleanIdentifier, cleanIdentifier, slugFallback
            );

            if (metadata != null) {
                registrarAlias(metadata, cleanIdentifier);
            }
            return Optional.ofNullable(metadata);
        } catch (EmptyResultDataAccessException e) {
            log.debug("[TenantMetadataCache] No se encontró metadata para el identificador: {}", cleanIdentifier);
            return Optional.empty();
        } catch (Exception e) {
            log.error("[TenantMetadataCache] Error al consultar metadata del tenant '{}': {}", cleanIdentifier, e.getMessage(), e);
            throw e;
        }
    }

    private void registrarAlias(TenantMetadata metadata, String requestedKey) {
        Set<String> aliases = ConcurrentHashMap.newKeySet();
        if (metadata.eventoId() != null) {
            aliases.add(metadata.eventoId().toString());
        }
        if (metadata.tenantId() != null && !metadata.tenantId().isBlank()) {
            aliases.add(metadata.tenantId().trim());
            aliases.add(metadata.tenantId().trim().toLowerCase());
        }
        if (metadata.slug() != null && !metadata.slug().isBlank()) {
            aliases.add(metadata.slug().trim());
            aliases.add(metadata.slug().trim().toLowerCase());
        }
        if (requestedKey != null && !requestedKey.isBlank()) {
            aliases.add(requestedKey.trim());
            aliases.add(requestedKey.trim().toLowerCase());
        }

        for (String alias : aliases) {
            keyAliases.computeIfAbsent(alias, k -> ConcurrentHashMap.newKeySet()).addAll(aliases);
        }

        Cache cache = cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE);
        if (cache != null) {
            Optional<TenantMetadata> wrapped = Optional.of(metadata);
            for (String alias : aliases) {
                cache.put(alias, wrapped);
            }
        }
    }

    /**
     * Invalida todas las claves de caché asociadas a un evento (UUID, slug, schemaName).
     */
    public void evict(UUID eventoId) {
        if (eventoId == null) return;
        evictByIdentifier(eventoId.toString());
    }

    /**
     * Invalida todas las claves de caché asociadas a un tenant_id o slug.
     */
    public void evictByTenant(String tenantIdentifier) {
        if (tenantIdentifier == null || tenantIdentifier.isBlank()) return;
        evictByIdentifier(tenantIdentifier.trim());
    }

    private void evictByIdentifier(String key) {
        Cache cache = cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE);
        if (cache == null || key == null) return;

        String cleanKey = key.trim();
        cache.evict(cleanKey);
        cache.evict(cleanKey.toLowerCase());

        Set<String> relatedAliases = keyAliases.remove(cleanKey);
        if (relatedAliases != null) {
            for (String alias : relatedAliases) {
                cache.evict(alias);
                keyAliases.remove(alias);
            }
        }
        Set<String> lowerAliases = keyAliases.remove(cleanKey.toLowerCase());
        if (lowerAliases != null) {
            for (String alias : lowerAliases) {
                cache.evict(alias);
                keyAliases.remove(alias);
            }
        }
        log.debug("[TenantMetadataCache] Caché desalojada para clave '{}' y sus alias relacionados.", key);
    }

    /**
     * Limpia completamente la caché de metadata de tenants.
     */
    public void evictAll() {
        Cache cache = cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE);
        if (cache != null) {
            cache.clear();
        }
        keyAliases.clear();
        log.debug("[TenantMetadataCache] Caché completamente limpiada.");
    }
}
