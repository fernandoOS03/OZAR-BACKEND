package com.zendov.core.security;

import com.zendov.core.exceptions.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitingServiceTest {

    private RateLimitingService rateLimitingService;

    @BeforeEach
    void setUp() {
        rateLimitingService = new RateLimitingService();
    }

    @Test
    @DisplayName("resolveClientIp: null request retorna 0.0.0.0")
    void testResolveClientIp_NullRequest_ReturnsDefault() {
        assertThat(rateLimitingService.resolveClientIp(null)).isEqualTo("0.0.0.0");
    }

    @Test
    @DisplayName("resolveClientIp: remoteAddr nulo o vacío retorna 0.0.0.0")
    void testResolveClientIp_NullOrBlankRemoteAddr_ReturnsDefault() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr(null);
        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("0.0.0.0");

        req.setRemoteAddr("   ");
        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("0.0.0.0");
    }

    @Test
    @DisplayName("resolveClientIp: cliente directo sin proxy configurado ignora cabeceras forwarded (anti-spoofing)")
    void testResolveClientIp_DirectClient_IgnoresForwardedHeaders() {
        // Sin proxies confiables configurados
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("203.0.113.50");
        req.addHeader("X-Forwarded-For", "198.51.100.1, 10.0.0.1");
        req.addHeader("X-Real-IP", "198.51.100.2");

        // No debe confiar en las cabeceras porque 203.0.113.50 no es proxy de confianza
        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("203.0.113.50");
    }

    @Test
    @DisplayName("resolveClientIp: proxy confiable en rango CIDR (172.16.0.0/12) extrae IP de X-Forwarded-For")
    void testResolveClientIp_TrustedProxyCidr_ExtractsXForwardedFor() {
        rateLimitingService.setTrustedProxies("127.0.0.1, 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16");

        MockHttpServletRequest req = new MockHttpServletRequest();
        // IP típica de contenedor en red bridge/overlay de Docker (ms-net)
        req.setRemoteAddr("172.18.0.2");
        req.addHeader("X-Forwarded-For", "203.0.113.195");

        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("203.0.113.195");
    }

    @Test
    @DisplayName("resolveClientIp: cadena multi-hop recorre de derecha a izquierda saltando proxies confiables")
    void testResolveClientIp_MultiHopChain_TraversesRightToLeft() {
        rateLimitingService.setTrustedProxies("127.0.0.1, 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16");

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("172.18.0.2");
        // Cadena: cliente real (203.0.113.195) -> proxy interno (10.0.1.20) -> proxy perimetral (172.18.0.2)
        req.addHeader("X-Forwarded-For", "203.0.113.195, 10.0.1.20");

        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("203.0.113.195");
    }

    @Test
    @DisplayName("resolveClientIp: proxy confiable extrae X-Real-IP cuando no hay X-Forwarded-For")
    void testResolveClientIp_TrustedProxy_ExtractsXRealIp() {
        rateLimitingService.setTrustedProxies("192.168.1.0/24");

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("192.168.1.10");
        req.addHeader("X-Real-IP", "198.51.100.77");

        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("198.51.100.77");
    }

    @Test
    @DisplayName("resolveClientIp: limpia IPs con puertos y corchetes IPv6")
    void testResolveClientIp_CleansPortsAndBrackets() {
        rateLimitingService.setTrustedProxies("127.0.0.1");

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("X-Forwarded-For", "203.0.113.50:8080");

        assertThat(rateLimitingService.resolveClientIp(req)).isEqualTo("203.0.113.50");

        MockHttpServletRequest reqIpv6 = new MockHttpServletRequest();
        reqIpv6.setRemoteAddr("127.0.0.1");
        reqIpv6.addHeader("X-Forwarded-For", "[2001:db8::1]:443");

        assertThat(rateLimitingService.resolveClientIp(reqIpv6)).isEqualTo("2001:db8::1");
    }

    @Test
    @DisplayName("isTrustedProxy: valida correctamente rangos CIDR privados, IPv6 y literales")
    void testIsTrustedProxy_CidrAndIpv6() {
        rateLimitingService.setTrustedProxies("127.0.0.1, 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16, ::1");

        // Rangos válidos
        assertThat(rateLimitingService.isTrustedProxy("127.0.0.1")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("172.18.0.2")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("172.31.255.254")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("10.250.1.5")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("192.168.1.1")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("::1")).isTrue();
        assertThat(rateLimitingService.isTrustedProxy("[::1]")).isTrue();

        // No confiables
        assertThat(rateLimitingService.isTrustedProxy("172.32.0.1")).isFalse();
        assertThat(rateLimitingService.isTrustedProxy("203.0.113.1")).isFalse();
        assertThat(rateLimitingService.isTrustedProxy("8.8.8.8")).isFalse();
        assertThat(rateLimitingService.isTrustedProxy(null)).isFalse();
        assertThat(rateLimitingService.isTrustedProxy("")).isFalse();
    }

    @Test
    @DisplayName("checkAllowed y reset: limita peticiones e interrumpe con RateLimitExceededException")
    void testRateLimiting_WindowAndReset() {
        String key = "test:ip:192.0.2.1";
        rateLimitingService.reset(key);

        for (int i = 0; i < 5; i++) {
            rateLimitingService.checkAllowed(key, 5);
        }

        // El 6to intento debe lanzar excepción
        assertThatThrownBy(() -> rateLimitingService.checkAllowed(key, 5))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining("Demasiados intentos");

        // Reset permite de nuevo
        rateLimitingService.reset(key);
        rateLimitingService.checkAllowed(key, 5);
    }
}
