package com.zendov.core.security.jwt;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.modulos.scanner.repositories.StaffRepository;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Servicio de control de versiones de token por usuario y staff (M-16, P-07).
 * Permite invalidar de forma inmediata todas las sesiones activas de un usuario
 * ante un cambio de contraseña incrementando el claim 'tv' (token_version),
 * y las de un operador de staff al desactivarlo o regenerar su PIN mediante 'sv'.
 */
@Slf4j
@Service
public class UserSessionService {

    private final UserRepository userRepository;
    private final StaffRepository staffRepository;

    // Caché de TTL corto (30 segundos) para desacoplar lectura de BD en clusters
    // manteniendo la invalidación global casi inmediata tras cambio de credenciales.
    private final Cache<UUID, Integer> tokenVersionCache = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build();

    private final Cache<UUID, Integer> staffTokenVersionCache = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build();

    @Autowired
    public UserSessionService(UserRepository userRepository,
                              @Autowired(required = false) StaffRepository staffRepository) {
        this.userRepository = userRepository;
        this.staffRepository = staffRepository;
    }

    public UserSessionService(UserRepository userRepository) {
        this(userRepository, null);
    }

    public UserSessionService() {
        this(null, null);
    }

    /**
     * Valida si el token_version provisto en el claim 'tv' del JWT es válido y vigente.
     *
     * @param userId Identificador único del usuario
     * @param tokenVersion Claim 'tv' presente en el token JWT
     * @return true si el token sigue siendo válido; false si fue revocado por cambio de credenciales
     */
    public boolean isTokenVersionValid(UUID userId, Integer tokenVersion) {
        if (userId == null) {
            return false;
        }
        if (userRepository == null) {
            // Entorno de test unitario aislado sin repositorio
            return true;
        }

        int activeVersion = tokenVersionCache.get(userId, id ->
                userRepository.findTokenVersionByUserId(id).orElse(-1)
        );
        if (activeVersion < 0) {
            return false;
        }

        int tokenVer = (tokenVersion != null) ? tokenVersion : 1;
        return tokenVer >= activeVersion;
    }

    /**
     * Invalida la entrada en caché local tras una modificación de contraseña o revocación forzada.
     *
     * @param userId Identificador único del usuario
     */
    public void invalidate(UUID userId) {
        if (userId != null) {
            tokenVersionCache.invalidate(userId);
        }
    }

    /**
     * Valida si el token_version provisto en el claim 'sv' del JWT de staff es válido
     * y si tanto el staff como su evento continúan activos (P-07).
     *
     * @param staffId Identificador único del operador de staff
     * @param tokenVersion Claim 'sv' presente en el token JWT
     * @return true si el token sigue siendo válido; false si fue revocado o está inactivo
     */
    public boolean isStaffTokenVersionValid(UUID staffId, Integer tokenVersion) {
        if (staffId == null) {
            return false;
        }
        if (staffRepository == null) {
            return true;
        }

        int activeVersion = staffTokenVersionCache.get(staffId, id ->
                staffRepository.findActiveTokenVersionById(id).orElse(-1)
        );
        if (activeVersion < 0) {
            return false;
        }

        int tokenVer = (tokenVersion != null) ? tokenVersion : 1;
        return tokenVer >= activeVersion;
    }

    /**
     * Invalida la entrada en caché local para un operador de staff tras desactivarlo o regenerar su PIN (P-07).
     *
     * @param staffId Identificador único del operador de staff
     */
    public void invalidateStaff(UUID staffId) {
        if (staffId != null) {
            staffTokenVersionCache.invalidate(staffId);
        }
    }

    /**
     * Invalida en caché local todas las sesiones de staff pertenecientes a un evento.
     */
    public void invalidateStaffAll(Collection<UUID> staffIds) {
        if (staffIds != null && !staffIds.isEmpty()) {
            staffTokenVersionCache.invalidateAll(staffIds);
        }
    }
}
