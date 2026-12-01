package com.zendov.core.multitenancy;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.shared.enums.ModuloEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Servicio centralizado de metadata de tenants y módulos con caché Caffeine explícita (M-01).
 *
 * Características:
 * - Consultas negativas cacheadas (Optional.empty) con TTL corto para evitar ataques de denegación de servicio por consultas repetitivas de identificadores inexistentes.
 * - Desalojo automático y límite máximo de entradas (2,000) sin mapas de alias en memoria no acotados.
 * - Consultas SQL segregadas por tipo de identificador (UUID, tenant_id, slug) para aprovechar los índices B-tree correspondientes sin CAST ni scans ineficientes.
 */
@Slf4j
@Service
public class TenantMetadataCacheService {

    private static final String SELECT_FIELDS = """
            SELECT e.id AS evento_id,
                   e.tenant_id,
                   e.slug,
                   e.organizador_id,
                   e.activo,
                   e.estado_evento,
                   ec.pagos_activo,
                   ec.viajes_activo,
                   ec.hoteles_activo,
                   ec.grupos_activo,
                   ec.fotochecks_activo,
                   ec.boletos_activo,
                   ec.notificaciones_activo,
                   ec.checkin_activo
            FROM public.eventos e
            LEFT JOIN public.event_configurations ec ON ec.evento_id = e.id
            """;

    private static final String SELECT_BY_ID = SELECT_FIELDS + " WHERE e.id = ? ORDER BY e.activo DESC LIMIT 1";
    private static final String SELECT_BY_TENANT_ID = SELECT_FIELDS + " WHERE e.tenant_id = ? ORDER BY e.activo DESC LIMIT 1";
    private static final String SELECT_BY_SLUG = SELECT_FIELDS + " WHERE e.slug = ? ORDER BY e.activo DESC LIMIT 1";

    private final JdbcTemplate jdbcTemplate;
    private final Cache<String, Optional<TenantMetadata>> cache;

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
            boolean checkinActivo,
            Set<ModuloEnum> activeModules,
            boolean finalizado) {

        public TenantMetadata(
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
                boolean checkinActivo,
                Set<ModuloEnum> activeModules) {
            this(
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
                    checkinActivo,
                    activeModules,
                    false
            );
        }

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
                    activeModules != null && activeModules.contains(ModuloEnum.CHECKIN),
                    activeModules != null ? activeModules : Collections.emptySet(),
                    false
            );
        }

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
                case CHECKIN -> checkinActivo;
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

    private final RowMapper<TenantMetadata> rowMapper = (rs, rowNum) -> {
        UUID eventoId = rs.getObject("evento_id", UUID.class);
        String tenantId = rs.getString("tenant_id");
        String slug = rs.getString("slug");
        UUID organizadorId = rs.getObject("organizador_id", UUID.class);
        boolean activo = rs.getBoolean("activo");

        boolean hasConfig = rs.getObject("pagos_activo") != null;
        boolean pagosActivo = hasConfig && rs.getBoolean("pagos_activo");
        boolean viajesActivo = hasConfig && rs.getBoolean("viajes_activo");
        boolean hotelesActivo = hasConfig && rs.getBoolean("hoteles_activo");
        boolean gruposActivo = hasConfig && rs.getBoolean("grupos_activo");
        boolean fotochecksActivo = hasConfig && rs.getBoolean("fotochecks_activo");
        boolean boletosActivo = hasConfig && rs.getBoolean("boletos_activo");
        boolean notificacionesActivo = hasConfig && rs.getBoolean("notificaciones_activo");
        boolean checkinActivo = hasConfig && rs.getBoolean("checkin_activo");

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
        if (checkinActivo) modulos.add(ModuloEnum.CHECKIN);

        boolean finalizado = false;
        try {
            finalizado = "FINALIZADO".equalsIgnoreCase(rs.getString("estado_evento"));
        } catch (java.sql.SQLException ignored) {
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
                checkinActivo,
                Collections.unmodifiableSet(modulos),
                finalizado
        );
    };

    @org.springframework.beans.factory.annotation.Autowired
    public TenantMetadataCacheService(JdbcTemplate jdbcTemplate, @org.springframework.beans.factory.annotation.Autowired(required = false) CacheManager cacheManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.cache = resolveCache(cacheManager);
    }

    public TenantMetadataCacheService(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, null);
    }

    @SuppressWarnings("unchecked")
    private Cache<String, Optional<TenantMetadata>> resolveCache(CacheManager cacheManager) {
        if (cacheManager != null) {
            org.springframework.cache.Cache springCache = cacheManager.getCache(CacheConfig.TENANT_METADATA_CACHE);
            if (springCache != null && springCache.getNativeCache() instanceof Cache<?, ?> nativeCache) {
                return (Cache<String, Optional<TenantMetadata>>) (Object) nativeCache;
            }
        }
        return Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(Duration.ofMinutes(5))
                .recordStats()
                .build();
    }

    /**
     * Consulta y cachea la metadata del tenant utilizando Caffeine de forma explícita.
     * Retorna Optional.empty() si el tenant/evento no existe, cacheando también
     * el resultado negativo para proteger la base de datos contra escaneos.
     */
    public Optional<TenantMetadata> getTenantMetadata(String tenantIdentifier) {
        if (tenantIdentifier == null || tenantIdentifier.isBlank()) {
            return Optional.empty();
        }

        String cleanIdentifier = tenantIdentifier.trim();
        String cacheKey = cleanIdentifier.toLowerCase(Locale.ROOT);

        Optional<TenantMetadata> cached = cache.getIfPresent(cacheKey);
        if (cached != null) {
            return cached;
        }

        Optional<TenantMetadata> loaded = cargarDesdeBd(cleanIdentifier);
        cache.put(cacheKey, loaded);

        if (loaded.isPresent()) {
            TenantMetadata metadata = loaded.get();
            // Registrar alias canónicos en la misma caché Caffeine protegida por maximumSize y TTL
            if (metadata.tenantId() != null && !metadata.tenantId().isBlank()) {
                cache.put(metadata.tenantId().trim().toLowerCase(Locale.ROOT), loaded);
                cache.put(metadata.tenantId().trim(), loaded);
            }
            if (metadata.eventoId() != null) {
                cache.put(metadata.eventoId().toString().toLowerCase(Locale.ROOT), loaded);
                cache.put(metadata.eventoId().toString(), loaded);
            }
            if (metadata.slug() != null && !metadata.slug().isBlank()) {
                cache.put(metadata.slug().trim().toLowerCase(Locale.ROOT), loaded);
                cache.put(metadata.slug().trim(), loaded);
            }
        }

        return loaded;
    }

    private Optional<TenantMetadata> cargarDesdeBd(String cleanIdentifier) {
        if (jdbcTemplate == null) {
            return Optional.empty();
        }

        try {
            TenantMetadata metadata;
            if (isUuid(cleanIdentifier)) {
                UUID id = UUID.fromString(cleanIdentifier);
                metadata = querySingle(SELECT_BY_ID, id);
            } else if (cleanIdentifier.toLowerCase(Locale.ROOT).startsWith("evt_")) {
                metadata = querySingle(SELECT_BY_TENANT_ID, cleanIdentifier);
            } else {
                metadata = querySingle(SELECT_BY_SLUG, cleanIdentifier);
            }

            return Optional.ofNullable(metadata);
        } catch (Exception e) {
            log.error("[TenantMetadataCache] Error al consultar metadata del tenant '{}': {}", cleanIdentifier, e.getMessage(), e);
            throw e;
        }
    }

    private TenantMetadata querySingle(String sql, Object param) {
        try {
            return jdbcTemplate.queryForObject(sql, rowMapper, param);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    private static boolean isUuid(String str) {
        if (str == null || str.length() != 36) {
            return false;
        }
        try {
            UUID.fromString(str);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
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
        if (key == null) return;
        String cleanKey = key.trim();
        String lowerKey = cleanKey.toLowerCase(Locale.ROOT);

        Optional<TenantMetadata> opt = cache.getIfPresent(lowerKey);
        if (opt == null || opt.isEmpty()) {
            opt = cache.getIfPresent(cleanKey);
        }

        cache.invalidate(cleanKey);
        cache.invalidate(lowerKey);

        if (opt != null && opt.isPresent()) {
            TenantMetadata meta = opt.get();
            if (meta.eventoId() != null) {
                cache.invalidate(meta.eventoId().toString());
                cache.invalidate(meta.eventoId().toString().toLowerCase(Locale.ROOT));
            }
            if (meta.tenantId() != null) {
                cache.invalidate(meta.tenantId().trim());
                cache.invalidate(meta.tenantId().trim().toLowerCase(Locale.ROOT));
            }
            if (meta.slug() != null) {
                cache.invalidate(meta.slug().trim());
                cache.invalidate(meta.slug().trim().toLowerCase(Locale.ROOT));
            }
        }
        log.debug("[TenantMetadataCache] Caché desalojada para clave '{}' y sus alias relacionados.", cleanKey);
    }

    /**
     * Limpia completamente la caché de metadata de tenants.
     */
    public void evictAll() {
        cache.invalidateAll();
        log.debug("[TenantMetadataCache] Caché completamente limpiada.");
    }
}
