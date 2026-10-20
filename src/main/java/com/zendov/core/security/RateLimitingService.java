package com.zendov.core.security;

import com.zendov.core.exceptions.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio en memoria de Rate Limiting con ventana deslizante (AUTH-05, AUTH-07).
 * Máximo 5 intentos fallidos por minuto por clave (IP + cuenta).
 */
@Slf4j
@Service
public class RateLimitingService {

    private static final long WINDOW_MS = 60_000L; // 1 minuto
    private static final int MAX_ATTEMPTS = 5;

    private final Map<String, List<Long>> attemptStore = new ConcurrentHashMap<>();

    /**
     * Valida si la clave tiene permitido realizar la operación.
     * Si ha alcanzado o superado el límite de fallos en la ventana de 1 minuto,
     * lanza RateLimitExceededException (HTTP 429).
     */
    public void checkAllowed(String key) {
        checkAllowed(key, MAX_ATTEMPTS);
    }

    /**
     * Valida si la clave tiene permitido realizar la operación con un límite personalizado.
     */
    public void checkAllowed(String key, int maxAttempts) {
        if (key == null || key.isBlank()) {
            return;
        }

        long now = System.currentTimeMillis();
        List<Long> timestamps = attemptStore.get(key);
        if (timestamps == null || timestamps.isEmpty()) {
            return;
        }

        synchronized (timestamps) {
            timestamps.removeIf(ts -> now - ts > WINDOW_MS);
            if (timestamps.size() >= maxAttempts) {
                long oldest = timestamps.get(0);
                long retryAfterSec = Math.max(1, (oldest + WINDOW_MS - now) / 1000);
                log.warn("[RateLimiter] Límite excedido para clave '{}'. Intentos={}/{}, retryAfter={}s",
                        key, timestamps.size(), maxAttempts, retryAfterSec);
                throw new RateLimitExceededException(
                        "Demasiados intentos fallidos. Por favor, espere " + retryAfterSec + " segundos antes de reintentar.",
                        retryAfterSec);
            }
        }
    }

    /**
     * Registra un fallo para la clave especificada.
     */
    public void recordFailure(String key) {
        if (key == null || key.isBlank()) {
            return;
        }

        long now = System.currentTimeMillis();
        attemptStore.compute(key, (k, timestamps) -> {
            if (timestamps == null) {
                timestamps = new ArrayList<>();
            }
            synchronized (timestamps) {
                timestamps.removeIf(ts -> now - ts > WINDOW_MS);
                timestamps.add(now);
            }
            return timestamps;
        });
        log.debug("[RateLimiter] Registrado fallo para clave '{}'", key);
    }

    /**
     * Resetea el conteo de fallos tras una operación exitosa.
     */
    public void reset(String key) {
        if (key != null) {
            attemptStore.remove(key);
        }
    }

    /**
     * Extrae la dirección IP cliente considerando cabeceras de proxy inverso (Cloudflare / Nginx).
     */
    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "0.0.0.0";
        }
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            return xForwardedFor.split(",")[0].trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isBlank()) {
            return xRealIp.trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "0.0.0.0";
    }

    /**
     * Limpieza periódica de claves inactivas cada minuto.
     */
    @Scheduled(fixedRate = 60000)
    public void cleanupInactiveKeys() {
        long now = System.currentTimeMillis();
        attemptStore.entrySet().removeIf(entry -> {
            List<Long> timestamps = entry.getValue();
            synchronized (timestamps) {
                timestamps.removeIf(ts -> now - ts > WINDOW_MS);
                return timestamps.isEmpty();
            }
        });
    }
}
