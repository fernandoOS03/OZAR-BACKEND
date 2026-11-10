package com.zendov.core.security.jwt;

import com.zendov.modulos.usuarios.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("UserSessionService: Validación de versiones de token e invalidación de sesiones (M-16)")
class UserSessionServiceTest {

    private UserRepository userRepository;
    private UserSessionService userSessionService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        userSessionService = new UserSessionService(userRepository);
    }

    @Test
    @DisplayName("isTokenVersionValid retorna true cuando la versión del token coincide con la activa en BD")
    void testValidTokenVersionMatches() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(1));

        assertTrue(userSessionService.isTokenVersionValid(userId, 1));
        // Consulta a BD debe estar cacheada para siguientes llamadas
        assertTrue(userSessionService.isTokenVersionValid(userId, 1));
        verify(userRepository, times(1)).findTokenVersionByUserId(userId);
    }

    @Test
    @DisplayName("isTokenVersionValid retorna false cuando el token tiene una versión anterior (sesión revocada)")
    void testObsoleteTokenVersionReturnsFalse() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(2));

        assertFalse(userSessionService.isTokenVersionValid(userId, 1));
    }

    @Test
    @DisplayName("Token legado sin claim 'tv' (null) es válido con versión 1 pero inválido si la versión subió a 2")
    void testLegacyTokenWithoutTvClaim() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(1));

        // Inicialmente tv null se evalúa como 1 >= 1 -> true
        assertTrue(userSessionService.isTokenVersionValid(userId, null));

        // Tras cambio de contraseña (versión 2 en BD):
        userSessionService.invalidate(userId);
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(2));

        // Token legado sin tv se evalúa como 1 >= 2 -> false (revocado!)
        assertFalse(userSessionService.isTokenVersionValid(userId, null));
    }

    @Test
    @DisplayName("invalidate remueve la entrada en caché forzando recarga de BD")
    void testInvalidateClearsCache() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(1), Optional.of(2));

        assertTrue(userSessionService.isTokenVersionValid(userId, 1));
        verify(userRepository, times(1)).findTokenVersionByUserId(userId);

        userSessionService.invalidate(userId);

        // Al consultar nuevamente tras invalidar, debe ir a BD y obtener la nueva versión (2)
        assertFalse(userSessionService.isTokenVersionValid(userId, 1));
        verify(userRepository, times(2)).findTokenVersionByUserId(userId);
    }

    @Test
    @DisplayName("isTokenVersionValid retorna false con userId nulo")
    void testNullUserIdReturnsFalse() {
        assertFalse(userSessionService.isTokenVersionValid(null, 1));
    }
}
