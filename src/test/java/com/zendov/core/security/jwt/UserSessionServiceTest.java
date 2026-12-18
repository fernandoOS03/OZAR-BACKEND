package com.zendov.core.security.jwt;

import com.zendov.modulos.scanner.repositories.StaffRepository;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("UserSessionService: Validación de versiones de token e invalidación de sesiones (M-16, P-07)")
class UserSessionServiceTest {

    private UserRepository userRepository;
    private StaffRepository staffRepository;
    private UserSessionService userSessionService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        staffRepository = mock(StaffRepository.class);
        userSessionService = new UserSessionService(userRepository, staffRepository);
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
    @DisplayName("isTokenVersionValid retorna false cuando el claim tv es 0 o menor que la versión activa")
    void testZeroTokenVersionFailsClosed() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(1));

        assertFalse(userSessionService.isTokenVersionValid(userId, 0));
        assertFalse(userSessionService.isTokenVersionValid(userId, -1));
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

    @Test
    @DisplayName("S-03: isTokenVersionValid retorna false cuando el usuario no existe o está inactivo (Optional.empty -> -1)")
    void testInactiveOrMissingUserReturnsFalse() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.empty());

        assertFalse(userSessionService.isTokenVersionValid(userId, 1));
        assertFalse(userSessionService.isTokenVersionValid(userId, null));
        verify(userRepository, times(1)).findTokenVersionByUserId(userId);

        // Si luego se reactiva con tokenVersion = 2, el token antiguo (tv=1) sigue siendo inválido tras invalidate
        userSessionService.invalidate(userId);
        when(userRepository.findTokenVersionByUserId(userId)).thenReturn(Optional.of(2));

        assertFalse(userSessionService.isTokenVersionValid(userId, 1));
        assertTrue(userSessionService.isTokenVersionValid(userId, 2));
    }

    @Test
    @DisplayName("isStaffTokenVersionValid retorna true si el staff está activo y la versión coincide (P-07)")
    void testStaffValidTokenVersionMatches() {
        UUID staffId = UUID.randomUUID();
        when(staffRepository.findActiveTokenVersionById(staffId)).thenReturn(Optional.of(1));

        assertTrue(userSessionService.isStaffTokenVersionValid(staffId, 1));
        assertTrue(userSessionService.isStaffTokenVersionValid(staffId, 1));
        verify(staffRepository, times(1)).findActiveTokenVersionById(staffId);
    }

    @Test
    @DisplayName("isStaffTokenVersionValid retorna false si el token de staff tiene versión obsoleta (P-07)")
    void testStaffObsoleteTokenVersionReturnsFalse() {
        UUID staffId = UUID.randomUUID();
        when(staffRepository.findActiveTokenVersionById(staffId)).thenReturn(Optional.of(2));

        assertFalse(userSessionService.isStaffTokenVersionValid(staffId, 1));
    }

    @Test
    @DisplayName("isStaffTokenVersionValid retorna false si el staff está inactivo o no existe (P-07)")
    void testInactiveStaffReturnsFalse() {
        UUID staffId = UUID.randomUUID();
        when(staffRepository.findActiveTokenVersionById(staffId)).thenReturn(Optional.empty());

        assertFalse(userSessionService.isStaffTokenVersionValid(staffId, 1));
        assertFalse(userSessionService.isStaffTokenVersionValid(null, 1));
    }

    @Test
    @DisplayName("invalidateStaff limpia caché y fuerza consulta actualizada de versión en BD (P-07)")
    void testInvalidateStaffClearsCache() {
        UUID staffId = UUID.randomUUID();
        when(staffRepository.findActiveTokenVersionById(staffId)).thenReturn(Optional.of(1), Optional.of(2));

        assertTrue(userSessionService.isStaffTokenVersionValid(staffId, 1));
        verify(staffRepository, times(1)).findActiveTokenVersionById(staffId);

        userSessionService.invalidateStaff(staffId);

        assertFalse(userSessionService.isStaffTokenVersionValid(staffId, 1));
        verify(staffRepository, times(2)).findActiveTokenVersionById(staffId);
    }
}
