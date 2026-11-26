package com.zendov.core.security.jwt;

import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;

@Component
public class JwtUtil {

    public static final String ISSUER = "zendov-api";
    public static final String AUDIENCE = "zendov-platform";

    // Debe ser un valor Base64 que represente al menos 32 bytes (256 bits).
    // Generada con: openssl rand -base64 48
    @Value("${jwt.secret.key:${jwt.secretString.key:}}")
    private String secretBase64;

    /**
     * Campo para compatibilidad con tests unitarios que usan ReflectionTestUtils.
     */
    private String CLAVE_SECRETA;

    @Value("${jwt.expiration.ms:${JWT_EXPIRATION_MS:86400000}}")
    private long expirationMs;

    @Value("${jwt.staff.expiration.ms:${JWT_STAFF_EXPIRATION_MS:28800000}}")
    private long staffExpirationMs = 28800000L;

    private SecretKey clave;

    @PostConstruct
    public void init() {
        if ((secretBase64 == null || secretBase64.isBlank()) && CLAVE_SECRETA != null) {
            secretBase64 = CLAVE_SECRETA;
        }
        if (secretBase64 == null || secretBase64.isBlank()) {
            throw new IllegalStateException("JWT_SECRET_KEY debe tener al menos 256 bits");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(secretBase64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT_SECRET_KEY debe tener al menos 256 bits", e);
        }
        if (raw.length < 32) {
            throw new IllegalStateException("JWT_SECRET_KEY debe tener al menos 256 bits");
        }
        this.clave = Keys.hmacShaKeyFor(raw);
    }

    public String generarToken(String sub) {
        return generarToken(sub, new HashMap<>());
    }

    public String generarToken(String sub, Map<String, Object> datosExtra) {
        Map<String, Object> claims = new HashMap<>();
        if (datosExtra != null) {
            claims.putAll(datosExtra);
        }

        // Claims estándar de seguridad (AUTH-04)
        if (!claims.containsKey("jti") && !claims.containsKey(Claims.ID)) {
            claims.put(Claims.ID, UUID.randomUUID().toString());
        }
        if (!claims.containsKey(Claims.ISSUER)) {
            claims.put(Claims.ISSUER, ISSUER);
        }
        if (!claims.containsKey(Claims.AUDIENCE)) {
            claims.put(Claims.AUDIENCE, AUDIENCE);
        }
        if (!claims.containsKey("token_type")) {
            claims.put("token_type", "USER");
        }

        long ttl = ("STAFF".equalsIgnoreCase(String.valueOf(claims.get("token_type"))) && expirationMs > 0 && staffExpirationMs > 0)
                ? staffExpirationMs
                : expirationMs;

        long now = System.currentTimeMillis();
        return Jwts.builder()
                .claims(claims)
                .subject(sub)
                .issuedAt(new Date(now))
                .expiration(new Date(now + ttl))
                .signWith(clave)
                .compact();
    }

    public Claims obtenerDatos(String token) {
        return Jwts.parser()
                .verifyWith(clave)
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String obtenerSubject(String token) {
        return obtenerDatos(token).getSubject();
    }
}
