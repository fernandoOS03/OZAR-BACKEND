package com.zendov.core.security.jwt;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servicio en memoria para la denylist de tokens JWT revocados (AUTH-06).
 * Almacena el claim jti junto con su timestamp de expiración y purga entradas caducadas.
 */
@Slf4j
@Service
public class JwtDenylistService {

    private final Map<String, Long> denylist = new ConcurrentHashMap<>();

    /**
     * Revoca un token dado su identificador único (jti) y su fecha de expiración en milisegundos.
     */
    public void revoke(String jti, long expiresAtMillis) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (expiresAtMillis > now) {
            denylist.put(jti, expiresAtMillis);
            log.info("[JwtDenylistService] Token jti={} revocado exitosamente hasta timestamp {}", jti, expiresAtMillis);
        }
    }

    /**
     * Verifica si un jti ha sido revocado y sigue dentro de su ventana de validez.
     */
    public boolean isRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        Long expiresAt = denylist.get(jti);
        if (expiresAt == null) {
            return false;
        }
        if (System.currentTimeMillis() > expiresAt) {
            denylist.remove(jti);
            return false;
        }
        return true;
    }

    /**
     * Tarea programada cada 5 minutos para eliminar tokens revocados que ya expiraron naturalmente.
     */
    @Scheduled(fixedRate = 300000)
    public void purgeExpiredTokens() {
        long now = System.currentTimeMillis();
        int initialSize = denylist.size();
        denylist.entrySet().removeIf(entry -> now > entry.getValue());
        int purged = initialSize - denylist.size();
        if (purged > 0) {
            log.debug("[JwtDenylistService] Purgados {} tokens expirados de la denylist", purged);
        }
    }
}
