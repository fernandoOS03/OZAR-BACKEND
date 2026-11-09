package com.zendov.core.security.jwt;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Shared persistent denylist for JWTs revoked before their natural expiry. */
@Slf4j
@Service
public class JwtDenylistService {

    private final JdbcTemplate jdbcTemplate;
    // Used only by the no-arg constructor in isolated unit tests.
    private final Map<String, Long> localFallback = new ConcurrentHashMap<>();

    // Guarda únicamente resultados positivos (TRUE) para evitar que un FALSE
    // cacheado en una réplica mantenga válido un token recién revocado en otra réplica (M-16).
    private final Cache<String, Boolean> denylistCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .build();

    @Autowired
    public JwtDenylistService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public JwtDenylistService() {
        this.jdbcTemplate = null;
    }

    public void revoke(String jti, long expiresAtMillis) {
        if (jti == null || jti.isBlank() || expiresAtMillis <= System.currentTimeMillis()) return;
        if (jdbcTemplate == null) {
            localFallback.put(jti, expiresAtMillis);
            denylistCache.put(jti, Boolean.TRUE);
            return;
        }
        jdbcTemplate.update("""
                INSERT INTO public.jwt_revoked_tokens (jti, expires_at)
                VALUES (?, ?)
                ON CONFLICT (jti) DO UPDATE SET expires_at = EXCLUDED.expires_at
                """, jti, new Timestamp(expiresAtMillis));
        denylistCache.put(jti, Boolean.TRUE);
    }

    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) return false;
        Boolean cached = denylistCache.getIfPresent(jti);
        if (Boolean.TRUE.equals(cached)) {
            return true;
        }
        boolean enBd = consultarEnBaseDeDatos(jti);
        if (enBd) {
            denylistCache.put(jti, Boolean.TRUE);
        }
        return enBd;
    }

    private boolean consultarEnBaseDeDatos(String key) {
        if (jdbcTemplate == null) {
            Long expiry = localFallback.get(key);
            if (expiry == null) return false;
            if (expiry <= System.currentTimeMillis()) {
                localFallback.remove(key, expiry);
                return false;
            }
            return true;
        }
        try {
            Boolean revoked = jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM public.jwt_revoked_tokens WHERE jti = ? AND expires_at > CURRENT_TIMESTAMP)",
                    Boolean.class, key);
            return Boolean.TRUE.equals(revoked);
        } catch (DataAccessException e) {
            throw e;
        }
    }

    @Scheduled(fixedRate = 300000)
    public void purgeExpiredTokens() {
        if (jdbcTemplate == null) {
            long now = System.currentTimeMillis();
            localFallback.entrySet().removeIf(entry -> now > entry.getValue());
            return;
        }
        int purged = jdbcTemplate.update("DELETE FROM public.jwt_revoked_tokens WHERE expires_at <= CURRENT_TIMESTAMP");
        if (purged > 0) log.debug("Purgados {} tokens revocados expirados", purged);
    }
}
