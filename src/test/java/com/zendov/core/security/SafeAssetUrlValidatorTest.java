package com.zendov.core.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class SafeAssetUrlValidatorTest {

    private SafeAssetUrlValidator validator;
    private static final String PUBLIC_R2_URL = "https://cdn.zendovevents.com/assets";

    @BeforeEach
    void setUp() {
        validator = new SafeAssetUrlValidator(PUBLIC_R2_URL);
    }

    @Test
    @DisplayName("Debe permitir URLs válidas que pertenezcan estrictamente al host configurado en CLOUDFLARE_PUBLIC_URL")
    void testPermitirUrlValida() {
        String validUrl = "https://cdn.zendovevents.com/assets/eventos/logos/123e4567-e89b-12d3-a456-426614174000.png";
        assertTrue(validator.isValid(validUrl));
    }

    @Test
    @DisplayName("Debe bloquear intento de SSRF hacia endpoint de metadata de Cloud (169.254.169.254)")
    void testBloquearMetadataCloud() {
        String ssrfUrl = "http://169.254.169.254/latest/meta-data/";
        assertFalse(validator.isValid(ssrfUrl));
        assertTrue(validator.isPrivateOrLocalHost("169.254.169.254"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1:8080/admin",
            "http://localhost:5432",
            "http://10.0.0.1/secret",
            "http://192.168.1.100/router",
            "http://172.16.0.5/internal",
            "http://172.31.255.255/internal",
            "http://0.0.0.0/",
            "http://[::1]/admin"
    })
    @DisplayName("Debe bloquear cualquier IP privada, de red interna o loopback")
    void testBloquearIpsPrivadas(String privateUrl) {
        assertFalse(validator.isValid(privateUrl));
    }

    @Test
    @DisplayName("Debe bloquear URLs con credenciales embebidas para evitar UserInfo Injection")
    void testBloquearUserInfoCredentials() {
        String credentialUrl = "https://admin:secret@cdn.zendovevents.com/image.png";
        assertFalse(validator.isValid(credentialUrl));
    }

    @Test
    @DisplayName("Debe bloquear URLs de dominios externos no autorizados")
    void testBloquearDominioExterno() {
        String externalUrl = "https://malicious-site.com/exploit.png";
        assertFalse(validator.isValid(externalUrl));
    }

    @Test
    @DisplayName("Debe bloquear esquemas peligrosos distintos a HTTPS")
    void testBloquearEsquemasNoHttps() {
        assertFalse(validator.isValid("file:///etc/passwd"));
        assertFalse(validator.isValid("ftp://cdn.zendovevents.com/file.png"));
        assertFalse(validator.isValid("gopher://cdn.zendovevents.com/file.png"));
        assertFalse(validator.isValid("javascript:alert(1)"));
    }

    @Test
    @DisplayName("Debe rechazar URLs con caracteres de escape o path traversal")
    void testBloquearPathTraversalYCaracteresInvalidos() {
        assertFalse(validator.isValid("https://cdn.zendovevents.com/../../etc/passwd"));
        assertFalse(validator.isValid("https://cdn.zendovevents.com/image.png\" onload=\"alert(1)"));
        assertFalse(validator.isValid("https://cdn.zendovevents.com/image.png\n"));
    }

    @Test
    @DisplayName("Constructor debe lanzar IllegalStateException si cloudflare.r2.public-url es nulo o vacio")
    void testConstructorFallaSiPublicUrlVacioONulo() {
        assertThrows(IllegalStateException.class, () -> new SafeAssetUrlValidator(null));
        assertThrows(IllegalStateException.class, () -> new SafeAssetUrlValidator(""));
        assertThrows(IllegalStateException.class, () -> new SafeAssetUrlValidator("   "));
    }

    @Test
    @DisplayName("Constructor debe lanzar IllegalStateException si la URL no contiene host")
    void testConstructorFallaSiNoContieneHost() {
        assertThrows(IllegalStateException.class, () -> new SafeAssetUrlValidator("no-host-url"));
    }
}
