package com.zendov.core.security;

import com.zendov.core.exceptions.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Shared, persistent fixed-window limiter for sensitive operations. */
@Slf4j
@Service
public class RateLimitingService {

    private static final long WINDOW_MS = 60_000L;
    private static final int MAX_ATTEMPTS = 5;

    private final JdbcTemplate jdbcTemplate;
    // Keeps plain unit-test construction independent from Spring and a database.
    private final Map<String, LocalWindow> localFallback = new ConcurrentHashMap<>();

    private record LocalWindow(long startedAt, int attempts) {}

    @Value("${security.rate-limit.trusted-proxies:}")
    private String trustedProxies = "";

    @Autowired
    public RateLimitingService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public RateLimitingService() {
        this.jdbcTemplate = null;
    }

    public void checkAllowed(String key) {
        checkAllowed(key, MAX_ATTEMPTS);
    }

    public void checkAllowed(String key, int maxAttempts) {
        if (key == null || key.isBlank()) return;
        long now = System.currentTimeMillis();
        LocalWindow window;
        if (jdbcTemplate == null) {
            window = localFallback.compute(key, (ignored, previous) -> {
                if (previous == null || now - previous.startedAt() >= WINDOW_MS) {
                    return new LocalWindow(now, 1);
                }
                return new LocalWindow(previous.startedAt(), Math.min(maxAttempts + 1, previous.attempts() + 1));
            });
        } else {
            window = jdbcTemplate.queryForObject("""
                    INSERT INTO public.auth_login_rate_limits (rate_limit_key, window_started_at, attempts)
                    VALUES (?, CURRENT_TIMESTAMP, 1)
                    ON CONFLICT (rate_limit_key) DO UPDATE SET
                      window_started_at = CASE
                        WHEN public.auth_login_rate_limits.window_started_at <= CURRENT_TIMESTAMP - INTERVAL '1 minute'
                          THEN CURRENT_TIMESTAMP
                        ELSE public.auth_login_rate_limits.window_started_at END,
                      attempts = CASE
                        WHEN public.auth_login_rate_limits.window_started_at <= CURRENT_TIMESTAMP - INTERVAL '1 minute'
                          THEN 1
                        ELSE LEAST(public.auth_login_rate_limits.attempts + 1, ? + 1) END
                    RETURNING window_started_at, attempts
                    """, (rs, rowNum) -> new LocalWindow(
                    rs.getTimestamp("window_started_at").getTime(), rs.getInt("attempts")), key, maxAttempts);
        }
        if (window.attempts() > maxAttempts) {
            long retryAfterSec = Math.max(1, (window.startedAt() + WINDOW_MS - now + 999) / 1000);
            log.warn("[RateLimiter] Límite excedido para clave '{}'. Intentos={}/{}, retryAfter={}s",
                    key, window.attempts(), maxAttempts, retryAfterSec);
            throw new RateLimitExceededException(
                    "Demasiados intentos. Por favor, espere " + retryAfterSec + " segundos antes de reintentar.",
                    retryAfterSec);
        }
    }

    public void reset(String key) {
        if (key == null) return;
        if (jdbcTemplate == null) {
            localFallback.remove(key);
        } else {
            jdbcTemplate.update("DELETE FROM public.auth_login_rate_limits WHERE rate_limit_key = ?", key);
        }
    }

    /** Forwarded IP headers are honored only when the direct peer is a configured proxy. */
    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) return "0.0.0.0";
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) remoteAddr = "0.0.0.0";
        if (!isTrustedProxy(remoteAddr)) return remoteAddr;

        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] chain = forwarded.split(",");
            for (int i = chain.length - 1; i >= 0; i--) {
                String candidate = chain[i].trim();
                if (!candidate.isEmpty() && !isTrustedProxy(candidate)) return candidate;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        return realIp != null && !realIp.isBlank() ? realIp.trim() : remoteAddr;
    }

    private boolean isTrustedProxy(String address) {
        if (trustedProxies == null || trustedProxies.isBlank()) return false;
        for (String proxy : trustedProxies.split(",")) {
            if (address.equals(proxy.trim())) return true;
        }
        return false;
    }

    @Scheduled(fixedRate = 60000)
    public void cleanupInactiveKeys() {
        long cutoff = System.currentTimeMillis() - WINDOW_MS;
        if (jdbcTemplate != null) {
            jdbcTemplate.update("DELETE FROM public.auth_login_rate_limits WHERE window_started_at <= CURRENT_TIMESTAMP - INTERVAL '1 minute'");
            return;
        }
        localFallback.entrySet().removeIf(entry -> entry.getValue().startedAt() <= cutoff);
    }
}
