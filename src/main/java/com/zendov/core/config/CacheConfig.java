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

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(
                TENANT_METADATA_CACHE,
                TENANT_TARIFAS_CACHE,
                FORMULARIO_CAMPOS_CACHE);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(2_000)
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .recordStats());
        return cacheManager;
    }
}
