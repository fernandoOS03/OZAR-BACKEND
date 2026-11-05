package com.zendov.core.security.jwt;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;

@Component
public class JwtUtil {

    public static final String ISSUER = "zendov-api";
    public static final String AUDIENCE = "zendov-platform";

    @Value("${jwt.secretString.key}")
    private String CLAVE_SECRETA;

    @Value("${jwt.expiration.ms:${JWT_EXPIRATION_MS:3600000}}")
    private long expirationMs;

    private SecretKey clave;

    @PostConstruct
    public void init() {
        this.clave = Keys.hmacShaKeyFor(CLAVE_SECRETA.getBytes(StandardCharsets.UTF_8));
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

        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(sub)
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + expirationMs))
                .signWith(clave, SignatureAlgorithm.HS256)
                .compact();
    }

    public Claims obtenerDatos(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(clave)
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    public boolean validarToken(String token, String sub) {
        try {
            Claims claims = obtenerDatos(token);
            return claims.getSubject().equals(sub);
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
