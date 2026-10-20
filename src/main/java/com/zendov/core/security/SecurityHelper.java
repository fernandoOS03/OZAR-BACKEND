package com.zendov.core.security;

import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("securityHelper")
@RequiredArgsConstructor
public class SecurityHelper {

    /**
     * Obtiene los detalles del principal actualmente autenticado en el sistema.
     * Si no hay autenticación válida o el principal no es CustomUserDetails,
     * lanza AuthenticationCredentialsNotFoundException (HTTP 401).
     */
    public CustomUserDetails getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new AuthenticationCredentialsNotFoundException("No hay sesión autenticada activa en el contexto");
        }

        Object principal = auth.getPrincipal();
        if (principal instanceof CustomUserDetails userDetails) {
            return userDetails;
        }

        throw new AuthenticationCredentialsNotFoundException("El principal de autenticación no es válido");
    }

    /**
     * Obtiene el UUID del usuario o staff autenticado.
     */
    public UUID getCurrentUserId() {
        return getCurrentUser().getUserId();
    }

    /**
     * Valida si el principal autenticado es un staff scanner.
     */
    public boolean isStaff() {
        return getCurrentUser().isStaff();
    }

    /**
     * Valida si el principal autenticado es un usuario de plataforma.
     */
    public boolean isUser() {
        return getCurrentUser().isUser();
    }

    /**
     * Obtiene el principal autenticado o null si no hay sesión activa.
     */
    public CustomUserDetails getCurrentUserOrNull() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CustomUserDetails cud) {
                return cud;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
