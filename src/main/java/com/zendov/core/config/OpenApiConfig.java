package com.zendov.core.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnClass(OpenAPI.class)
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
public class OpenApiConfig {

        @Bean
        public OpenAPI customOpenAPI() {
                final String bearerAuth = "bearerAuth";
                final String tenantHeaderAuth = "X-Tenant-ID";

                return new OpenAPI()
                                .info(new Info()
                                                .title("ZENDOV Eventos API")
                                                .version("1.0")
                                                .description("Documentación de APIs para el proyecto ZENDOV Eventos"))
                                .addSecurityItem(new SecurityRequirement()
                                                .addList(bearerAuth)
                                                .addList(tenantHeaderAuth))
                                .components(new Components()
                                                .addSecuritySchemes(bearerAuth,
                                                                new SecurityScheme()
                                                                                .name(bearerAuth)
                                                                                .type(SecurityScheme.Type.HTTP)
                                                                                .scheme("bearer")
                                                                                .bearerFormat("JWT"))
                                                .addSecuritySchemes(tenantHeaderAuth,
                                                                new SecurityScheme()
                                                                                .name(tenantHeaderAuth)
                                                                                .type(SecurityScheme.Type.APIKEY)
                                                                                .in(SecurityScheme.In.HEADER)
                                                                                .description("Identificador o UUID del evento/tenant (ej: evt_campamento)")));
        }
}
