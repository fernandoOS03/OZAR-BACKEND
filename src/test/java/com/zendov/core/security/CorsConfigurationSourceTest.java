package com.zendov.core.security;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorsConfigurationSourceTest {

    private CorsConfigurationSource buildSource(List<String> allowedOrigins) {
        SecurityConfig config = new SecurityConfig();
        ReflectionTestUtils.setField(config, "corsAllowedOrigins", allowedOrigins);
        return config.corsConfigurationSource();
    }

    private CorsConfiguration configurationOf(CorsConfigurationSource source) {
        return source.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/v1/health"));
    }

    @Test
    @DisplayName("Orígenes concretos: se usan exactamente, sin fallback residual a localhost")
    void concreteOriginsAreUsedVerbatim() {
        CorsConfiguration configuration = configurationOf(
                buildSource(List.of("https://app.ozar.com", "https://admin.ozar.com")));

        assertEquals(List.of("https://app.ozar.com", "https://admin.ozar.com"),
                configuration.getAllowedOrigins());
        assertNull(configuration.getAllowedOriginPatterns());
        assertTrue(configuration.getAllowCredentials());
    }

    @Test
    @DisplayName("Espacios en blanco se recortan y los vacíos se descartan")
    void blanksAreTrimmedAndIgnored() {
        CorsConfiguration configuration = configurationOf(
                buildSource(List.of("  http://localhost:5173  ", "", "   ")));

        assertEquals(List.of("http://localhost:5173"), configuration.getAllowedOrigins());
    }

    @Test
    @DisplayName("Wildcard '*': falla al arrancar por incompatibilidad con allowCredentials(true) (M-22)")
    void wildcardFailsFast() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> buildSource(List.of("*")));
        assertTrue(exception.getMessage().contains("CORS_ALLOWED_ORIGINS no admite '*' con credenciales"));
    }

    @Test
    @DisplayName("Wildcard '*' combinado con otros orígenes: también falla al arrancar (M-22)")
    void wildcardWithOtherOriginsFailsFast() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> buildSource(List.of("http://localhost:5173", "*")));
        assertTrue(exception.getMessage().contains("CORS_ALLOWED_ORIGINS no admite '*' con credenciales"));
    }

    @Test
    @DisplayName("Lista vacía: falla al arrancar en lugar de caer silenciosamente a localhost")
    void emptyListFailsFast() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> buildSource(List.of()));
        assertTrue(exception.getMessage().contains("cors.allowed-origins"));
    }

    @Test
    @DisplayName("Lista solo con espacios: falla al arrancar")
    void blankOnlyListFailsFast() {
        assertThrows(IllegalStateException.class,
                () -> buildSource(List.of(" ", "")));
    }

    @Test
    @DisplayName("Métodos, headers expuestos y credentials permanecen intactos")
    void corsDefaultsRemainStandardized() {
        CorsConfiguration configuration = configurationOf(buildSource(List.of("http://localhost:5173")));

        assertEquals(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"),
                configuration.getAllowedMethods());
        assertEquals(List.of("Authorization", "Content-Type", "X-Tenant-ID", "Accept", "X-Internal-Migration-Key", "Idempotency-Key", "X-XSRF-TOKEN"),
                configuration.getAllowedHeaders());
        assertEquals(List.of("idempotency-key"), configuration.checkHeaders(List.of("idempotency-key")));
        assertEquals(List.of("Authorization", "Retry-After", "Content-Disposition"), configuration.getExposedHeaders());
        assertTrue(configuration.getAllowCredentials());
    }
}
