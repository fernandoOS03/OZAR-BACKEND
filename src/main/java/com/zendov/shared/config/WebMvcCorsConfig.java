package com.zendov.shared.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Configuración global de CORS para Spring Boot Web MVC.
 * Configura maxAge en 86400L (24 horas) para cachear en el navegador las respuestas preflight OPTIONS.
 */
@Configuration
public class WebMvcCorsConfig implements WebMvcConfigurer {

    @Value("${cors.allowed-origins:}")
    private List<String> corsAllowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = (corsAllowedOrigins == null || corsAllowedOrigins.isEmpty())
                ? new String[] { "http://localhost:5173" }
                : corsAllowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toArray(String[]::new);

        registry.addMapping("/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Tenant-ID", "Accept", "X-Internal-Migration-Key", "Idempotency-Key")
                .exposedHeaders("Authorization", "Retry-After")
                .allowCredentials(true)
                .maxAge(86400L);
    }
}
