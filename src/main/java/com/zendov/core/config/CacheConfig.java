package com.zendov.core.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Configuration
@EnableCaching
public class CacheConfig {

    public static final String TENANT_METADATA_CACHE = "tenantMetadata";
    public static final String TENANT_TARIFAS_CACHE = "tenantTarifas";
    public static final String FORMULARIO_CAMPOS_CACHE = "formularioCampos";
    public static final String FORMULARIO_PUBLICO_CACHE = "formularioPublico";
    public static final String DASHBOARD_CACHE = "dashboard";
    public static final String RESUMEN_CACHE = "resumen";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(
                TENANT_METADATA_CACHE,
                TENANT_TARIFAS_CACHE,
                FORMULARIO_CAMPOS_CACHE,
                FORMULARIO_PUBLICO_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .recordStats());

        // M-18: Cachés de reportes y dashboard unificadas en Caffeine con TTL de 60 segundos
        cacheManager.registerCustomCache(DASHBOARD_CACHE, Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .recordStats()
                .build());
        cacheManager.registerCustomCache(RESUMEN_CACHE, Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .recordStats()
                .build());

        return cacheManager;
    }
}
