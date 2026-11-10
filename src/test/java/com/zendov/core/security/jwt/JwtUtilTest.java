package com.zendov.core.security.jwt;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("JwtUtil: Validación de entropía y ciclo de vida de tokens (C-04)")
class JwtUtilTest {

    private JwtUtil jwtUtil;

    // Clave válida de 48 bytes (384 bits > 256 bits) codificada en Base64
    private static final String CLAVE_VALIDA_BASE64 =
            Base64.getEncoder().encodeToString("123456789012345678901234567890123456789012345678".getBytes(StandardCharsets.UTF_8));

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 3600000L);
    }

    @Test
    @DisplayName("init() tiene éxito cuando la clave es Base64 válida con >= 256 bits")
    void testInitExitosaConClaveValida() {
        ReflectionTestUtils.setField(jwtUtil, "secretBase64", CLAVE_VALIDA_BASE64);
        assertDoesNotThrow(() -> jwtUtil.init());

        String token = jwtUtil.generarToken("test-user-id");
        assertNotNull(token);
        assertTrue(jwtUtil.validarToken(token, "test-user-id"));
        assertFalse(jwtUtil.validarToken(token, "otro-user-id"));

        Claims claims = jwtUtil.obtenerDatos(token);
        assertEquals("test-user-id", claims.getSubject());
        assertEquals(JwtUtil.ISSUER, claims.getIssuer());
        assertTrue(claims.getAudience().contains(JwtUtil.AUDIENCE));
        assertEquals("USER", claims.get("token_type"));
        assertNotNull(claims.getId());
    }

    @Test
    @DisplayName("init() falla cuando la clave no es Base64 válida")
    void testInitFallaCuandoNoEsBase64() {
        // Frase legible en texto plano que no cumple formato Base64
        ReflectionTestUtils.setField(jwtUtil, "secretBase64", "Esta es una frase en español de prueba!");
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> jwtUtil.init());
        assertTrue(ex.getMessage().contains("JWT_SECRET_KEY debe tener al menos 256 bits"));
    }

    @Test
    @DisplayName("init() falla cuando la clave tiene menos de 256 bits (32 bytes)")
    void testInitFallaCuandoTieneMenosDe256Bits() {
        // 16 bytes = 128 bits (< 256 bits) codificado en Base64
        String claveCorta = Base64.getEncoder().encodeToString("1234567890123456".getBytes(StandardCharsets.UTF_8));
        ReflectionTestUtils.setField(jwtUtil, "secretBase64", claveCorta);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> jwtUtil.init());
        assertEquals("JWT_SECRET_KEY debe tener al menos 256 bits", ex.getMessage());
    }

    @Test
    @DisplayName("init() falla cuando la clave es nula o vacía")
    void testInitFallaCuandoClaveEsNulaOVacia() {
        ReflectionTestUtils.setField(jwtUtil, "secretBase64", null);
        assertThrows(IllegalStateException.class, () -> jwtUtil.init());

        ReflectionTestUtils.setField(jwtUtil, "secretBase64", "   ");
        assertThrows(IllegalStateException.class, () -> jwtUtil.init());
    }

    @Test
    @DisplayName("init() soporta retrocompatibilidad mediante campo CLAVE_SECRETA")
    void testInitRetrocompatibilidadConClaveSecreta() {
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA", CLAVE_VALIDA_BASE64);
        assertDoesNotThrow(() -> jwtUtil.init());
        assertTrue(jwtUtil.validarToken(jwtUtil.generarToken("user-compat"), "user-compat"));
    }

    @Test
    @DisplayName("generarToken() incluye claims adicionales personalizados")
    void testGenerarTokenConClaimsExtra() {
        ReflectionTestUtils.setField(jwtUtil, "secretBase64", CLAVE_VALIDA_BASE64);
        jwtUtil.init();

        Map<String, Object> extra = Map.of("tenantId", "tenant-123", "rol", "ADMIN");
        String token = jwtUtil.generarToken("admin@test.com", extra);

        Claims claims = jwtUtil.obtenerDatos(token);
        assertEquals("admin@test.com", claims.getSubject());
        assertEquals("tenant-123", claims.get("tenantId"));
        assertEquals("ADMIN", claims.get("rol"));
        assertEquals("USER", claims.get("token_type"));
    }
}
