package com.zendov.core.security;

import com.zendov.core.exceptions.RateLimitExceededException;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    private volatile List<IpAddressMatcher> trustedProxyMatchers = Collections.emptyList();
    private volatile Set<String> literalTrustedProxies = Collections.emptySet();

    @Autowired
    public RateLimitingService(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, null);
    }

    public RateLimitingService() {
        this(null, null);
    }

    public RateLimitingService(String trustedProxies) {
        this(null, trustedProxies);
    }

    public RateLimitingService(JdbcTemplate jdbcTemplate, String trustedProxies) {
        this.jdbcTemplate = jdbcTemplate;
        if (trustedProxies != null) {
            setTrustedProxies(trustedProxies);
        }
    }

    @PostConstruct
    public void init() {
        updateTrustedProxyMatchers();
    }

    public void setTrustedProxies(String proxies) {
        this.trustedProxies = proxies != null ? proxies : "";
        updateTrustedProxyMatchers();
    }

    private synchronized void updateTrustedProxyMatchers() {
        if (trustedProxies == null || trustedProxies.isBlank()) {
            this.trustedProxyMatchers = Collections.emptyList();
            this.literalTrustedProxies = Collections.emptySet();
            return;
        }

        List<IpAddressMatcher> matchers = new ArrayList<>();
        Set<String> literals = new HashSet<>();

        for (String proxy : trustedProxies.split(",")) {
            String trimmed = proxy.trim();
            if (trimmed.isEmpty()) continue;
            literals.add(trimmed.toLowerCase());
            String clean = cleanIp(trimmed);
            if (!clean.isEmpty()) {
                literals.add(clean.toLowerCase());
            }
            try {
                matchers.add(new IpAddressMatcher(trimmed));
            } catch (Exception e) {
                log.debug("[RateLimiter] Proxy confiable no es patrón CIDR/IP estricto ('{}'), usando comparación literal: {}", trimmed, e.getMessage());
            }
        }

        this.trustedProxyMatchers = Collections.unmodifiableList(matchers);
        this.literalTrustedProxies = Collections.unmodifiableSet(literals);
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
                String candidate = cleanIp(chain[i]);
                if (!candidate.isEmpty() && !isTrustedProxy(candidate)) return candidate;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            String candidate = cleanIp(realIp);
            if (!candidate.isEmpty() && !isTrustedProxy(candidate)) return candidate;
        }
        return remoteAddr;
    }

    public boolean isTrustedProxy(String address) {
        if (address == null || address.isBlank()) return false;
        if (trustedProxies == null || trustedProxies.isBlank()) return false;

        String cleanAddress = cleanIp(address);
        if (cleanAddress.isEmpty()) return false;

        // Inicialización perezosa si se instanció sin @PostConstruct (p.ej. tests directos)
        if (this.trustedProxyMatchers.isEmpty() && this.literalTrustedProxies.isEmpty()) {
            updateTrustedProxyMatchers();
        }

        String lowerClean = cleanAddress.toLowerCase();
        if (literalTrustedProxies.contains(lowerClean) || literalTrustedProxies.contains(address.trim().toLowerCase())) {
            return true;
        }

        for (IpAddressMatcher matcher : trustedProxyMatchers) {
            try {
                if (matcher.matches(cleanAddress)) {
                    return true;
                }
            } catch (Exception ignored) {
                // Dirección no válida o discrepancia IPv4/IPv6 ignorada
            }
        }
        return false;
    }

    private String cleanIp(String ip) {
        if (ip == null) return "";
        String trimmed = ip.trim();
        if (trimmed.isEmpty()) return "";

        // IPv6 en corchetes: [2001:db8::1] o [2001:db8::1]:8080
        if (trimmed.startsWith("[")) {
            int closeBracket = trimmed.indexOf(']');
            if (closeBracket > 0) {
                return trimmed.substring(1, closeBracket).trim();
            }
        }

        // IPv4 con puerto: 192.168.1.1:8080 (exactamente un dos puntos)
        int colonIdx = trimmed.indexOf(':');
        if (colonIdx > 0 && colonIdx == trimmed.lastIndexOf(':')) {
            return trimmed.substring(0, colonIdx).trim();
        }

        return trimmed;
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
