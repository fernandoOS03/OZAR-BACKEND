package com.zendov.modulos.auth.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.zendov.core.security.jwt.UserSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServicePasswordChangeTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private RateLimitingService rateLimitingService;
    @Mock
    private UserSessionService userSessionService;

    @InjectMocks
    private AuthService authService;

    private final String contrasenaActual = "Actual123456!";
    private final String contrasenaNueva = "Nueva123456!";
    private final String hashActual = "hash-actual";

    @Test
    void cambiarPassword_actualizaHashEIncrementaTokenVersionCuandoLaContrasenaActualEsCorrecta() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(hashActual)
                .tokenVersion(1)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(contrasenaActual, hashActual)).thenReturn(true);
        when(passwordEncoder.matches(contrasenaNueva, hashActual)).thenReturn(false);
        when(passwordEncoder.encode(contrasenaNueva)).thenReturn("hash-nuevo");

        authService.cambiarPassword(userId,
                new ChangePasswordRequest(contrasenaActual, contrasenaNueva));

        assertEquals("hash-nuevo", usuario.getPassword());
        assertEquals(2, usuario.getTokenVersion(), "tokenVersion debe incrementarse para revocar sesiones previas");
        verify(userRepository).save(usuario);
        verify(userSessionService).invalidate(userId);
    }

    @Test
    void cambiarPassword_rechazaCuandoLaContrasenaActualEsIncorrecta() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(hashActual)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(contrasenaActual, hashActual)).thenReturn(false);

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(userId,
                        new ChangePasswordRequest(contrasenaActual, contrasenaNueva)));

        assertEquals("La contraseña actual es incorrecta", error.getMessage());
        verify(userRepository, never()).save(any(UsersEntity.class));
    }

    @Test
    void cambiarPassword_rechazaCuandoLaNuevaEsIgualALaActual() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(hashActual)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(contrasenaActual, hashActual)).thenReturn(true);
        when(passwordEncoder.matches(contrasenaNueva, hashActual)).thenReturn(true);

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(userId,
                        new ChangePasswordRequest(contrasenaActual, contrasenaNueva)));

        assertEquals("La nueva contraseña debe ser diferente a la actual", error.getMessage());
        verify(userRepository, never()).save(any(UsersEntity.class));
    }

    @Test
    void cambiarPassword_rechazaCuandoElUsuarioNoExiste() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(userId,
                        new ChangePasswordRequest(contrasenaActual, contrasenaNueva)));

        assertEquals("Usuario no encontrado", error.getMessage());
        verify(userRepository, never()).save(any(UsersEntity.class));
    }
}
