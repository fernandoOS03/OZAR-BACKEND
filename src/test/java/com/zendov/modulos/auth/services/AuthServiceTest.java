package com.zendov.modulos.auth.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.RateLimitExceededException;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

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

    private Validator validator;

    private static final String CONTRASENA_ACTUAL = "Actual123456!";
    private static final String CONTRASENA_NUEVA = "Nueva123456!";
    private static final String HASH_ACTUAL = "hash-actual";

    @BeforeEach
    void setUp() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            validator = factory.getValidator();
        }
    }

    @Test
    @DisplayName("Login con usuario inexistente ejecuta DUMMY_HASH y lanza BadCredentialsException genérico")
    void login_usuarioInexistente_lanzaBadCredentialsException() {
        String email = "noexiste@zendov.com";
        String password = "Password123!";
        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, password);

        when(userRepository.findByEmail(email)).thenReturn(Optional.empty());
        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> authService.login(request, "192.168.1.10"));

        assertEquals("Usuario o contraseña incorrectos", ex.getMessage());
        verify(passwordEncoder, times(1)).matches(eq(password), eq(AuthService.DUMMY_HASH));
        verify(rateLimitingService, never()).reset(anyString());
    }

    @Test
    @DisplayName("Login con usuario inexistente y contraseña incorrecta producen la misma excepción y mensaje")
    void login_usuarioInexistenteYPasswordIncorrecta_mismaExcepcionYMensaje() {
        String emailInexistente = "noexiste@zendov.com";
        String emailExistente = "admin@zendov.com";
        String password = "WrongPassword!";
        String userHash = "$2a$10$realUserHashStoredInDatabaseXYZ123456789";

        UsersEntity usuario = UsersEntity.builder()
                .userId(UUID.randomUUID())
                .email(emailExistente)
                .password(userHash)
                .estado(1)
                .nombre("Admin")
                .apellidos("Activo")
                .build();

        when(userRepository.findByEmail(emailInexistente)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(emailExistente)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);

        RuntimeException inexistente = assertThrows(RuntimeException.class,
                () -> authService.login(new LoginAdminRequestDTO(emailInexistente, password), "192.168.1.10"));
        RuntimeException passwordMala = assertThrows(RuntimeException.class,
                () -> authService.login(new LoginAdminRequestDTO(emailExistente, password), "192.168.1.10"));

        assertEquals(BadCredentialsException.class, inexistente.getClass());
        assertEquals(inexistente.getClass(), passwordMala.getClass());
        assertEquals(inexistente.getMessage(), passwordMala.getMessage());
        assertEquals(AuthService.INVALID_CREDENTIALS_MESSAGE, inexistente.getMessage());
    }

    @Test
    @DisplayName("Login aplica límite por IP (login:ip:{ip}) antes de consultar el usuario")
    void login_aplicaLimitePorIpSinEmail() {
        String email = "noexiste@zendov.com";
        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, "Password123!");

        when(userRepository.findByEmail(email)).thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class, () -> authService.login(request, "192.168.1.10"));

        verify(rateLimitingService).checkAllowed("login:ip:192.168.1.10", AuthService.MAX_LOGIN_ATTEMPTS_PER_IP);
        verify(rateLimitingService).checkAllowed("login:192.168.1.10:" + email);
        assertEquals(20, AuthService.MAX_LOGIN_ATTEMPTS_PER_IP);
    }

    @Test
    @DisplayName("Login bloquea cuando se excede límite por IP sin consultar repositorio")
    void login_limitePorIpExcedido_lanzaRateLimitExceededException() {
        String email = "otro@zendov.com";
        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, "Password123!");

        doThrow(new RateLimitExceededException("Demasiados intentos", 30L))
                .when(rateLimitingService).checkAllowed("login:ip:192.168.1.10", AuthService.MAX_LOGIN_ATTEMPTS_PER_IP);

        assertThrows(RateLimitExceededException.class, () -> authService.login(request, "192.168.1.10"));

        verifyNoInteractions(userRepository);
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @DisplayName("Límite por IP bloquea el barrido de correos distintos desde la misma IP")
    void login_barridoDeCorreosDesdeMismaIp_seBloqueaConLimiteReal() {
        AuthService servicioConLimiteReal = new AuthService(
                userRepository, passwordEncoder, jwtUtil, new RateLimitingService(), userSessionService);
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

        for (int i = 1; i <= AuthService.MAX_LOGIN_ATTEMPTS_PER_IP; i++) {
            LoginAdminRequestDTO request = new LoginAdminRequestDTO("barrido" + i + "@zendov.com", "Password123!");
            assertThrows(BadCredentialsException.class, () -> servicioConLimiteReal.login(request, "10.9.8.7"));
        }

        LoginAdminRequestDTO siguiente = new LoginAdminRequestDTO("barrido-final@zendov.com", "Password123!");
        assertThrows(RateLimitExceededException.class, () -> servicioConLimiteReal.login(siguiente, "10.9.8.7"));
    }

    @Test
    @DisplayName("Usuario con estado inactivo ejecuta matches() y lanza BadCredentialsException")
    void login_usuarioInactivo_ejecutaMatchesYLanzaBadCredentialsException() {
        String email = "inactivo@zendov.com";
        String password = "Password123!";
        String userHash = "$2a$10$realUserHashStoredInDatabaseXYZ123456789";

        UsersEntity usuarioInactivo = UsersEntity.builder()
                .userId(UUID.randomUUID())
                .email(email)
                .password(userHash)
                .estado(0)
                .nombre("Admin")
                .apellidos("Inactivo")
                .build();

        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, password);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(usuarioInactivo));
        when(passwordEncoder.matches(eq(password), eq(userHash))).thenReturn(true);

        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> authService.login(request, "192.168.1.10"));

        assertEquals("Usuario o contraseña incorrectos", ex.getMessage());
        verify(passwordEncoder, times(1)).matches(eq(password), eq(userHash));
        verify(rateLimitingService, never()).reset(anyString());
    }

    @Test
    @DisplayName("Contraseña incorrecta lanza BadCredentialsException")
    void login_passwordIncorrecta_lanzaBadCredentialsException() {
        String email = "admin@zendov.com";
        String password = "WrongPassword!";
        String userHash = "$2a$10$realUserHashStoredInDatabaseXYZ123456789";

        UsersEntity usuario = UsersEntity.builder()
                .userId(UUID.randomUUID())
                .email(email)
                .password(userHash)
                .estado(1)
                .nombre("Admin")
                .apellidos("Activo")
                .build();

        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, password);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(eq(password), eq(userHash))).thenReturn(false);

        BadCredentialsException ex = assertThrows(BadCredentialsException.class,
                () -> authService.login(request, "192.168.1.10"));

        assertEquals("Usuario o contraseña incorrectos", ex.getMessage());
        verify(passwordEncoder, times(1)).matches(eq(password), eq(userHash));
        verify(rateLimitingService, never()).reset(anyString());
    }

    @Test
    @DisplayName("Login exitoso retorna token y datos del usuario, y resetea rate limiter")
    void login_exitoso_retornaAuthResultDTO() {
        String email = "admin@zendov.com";
        String password = "CorrectPassword123!";
        String userHash = "$2a$10$realUserHashStoredInDatabaseXYZ123456789";
        UUID userId = UUID.randomUUID();

        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email(email)
                .password(userHash)
                .estado(1)
                .tokenVersion(2)
                .nombre("Admin")
                .apellidos("Zendov")
                .build();

        LoginAdminRequestDTO request = new LoginAdminRequestDTO(email, password);

        when(userRepository.findByEmail(email)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(eq(password), eq(userHash))).thenReturn(true);
        when(jwtUtil.generarToken(eq(email), anyMap())).thenReturn("token.jwt.valido");

        AuthResultDTO result = authService.login(request, "192.168.1.10");

        assertNotNull(result);
        assertEquals("token.jwt.valido", result.token());
        assertEquals(userId, result.user().userId());
        assertEquals("Admin Zendov", result.user().name());
        verify(rateLimitingService, times(1)).reset(eq("login:192.168.1.10:" + email));
    }

    @Test
    @DisplayName("Validaciones Bean Validation en LoginAdminRequestDTO")
    void validacion_loginAdminRequestDTO() {
        LoginAdminRequestDTO valido = new LoginAdminRequestDTO("admin@zendov.com", "SecurePassword123!");
        assertTrue(validator.validate(valido).isEmpty());

        String longEmail = "a".repeat(245) + "@zendov.com";
        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesEmail =
                validator.validate(new LoginAdminRequestDTO(longEmail, "Password123!"));
        assertFalse(violacionesEmail.isEmpty());
        assertTrue(violacionesEmail.stream().anyMatch(v -> v.getPropertyPath().toString().equals("email")));

        String longPassword = "p".repeat(129);
        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesPass =
                validator.validate(new LoginAdminRequestDTO("admin@zendov.com", longPassword));
        assertFalse(violacionesPass.isEmpty());
        assertTrue(violacionesPass.stream().anyMatch(v -> v.getPropertyPath().toString().equals("password")));

        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesBlanco =
                validator.validate(new LoginAdminRequestDTO("", ""));
        assertEquals(2, violacionesBlanco.size());
    }

    @Test
    @DisplayName("cambiarPassword actualiza hash, incrementa tokenVersion e invalida caché de sesión")
    void cambiarPassword_actualizaHashEIncrementaTokenVersion() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(HASH_ACTUAL)
                .tokenVersion(1)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(CONTRASENA_ACTUAL, HASH_ACTUAL)).thenReturn(true);
        when(passwordEncoder.matches(CONTRASENA_NUEVA, HASH_ACTUAL)).thenReturn(false);
        when(passwordEncoder.encode(CONTRASENA_NUEVA)).thenReturn("hash-nuevo");

        authService.cambiarPassword(userId, new ChangePasswordRequest(CONTRASENA_ACTUAL, CONTRASENA_NUEVA));

        assertEquals("hash-nuevo", usuario.getPassword());
        assertEquals(2, usuario.getTokenVersion());
        verify(userRepository).save(usuario);
        verify(userSessionService).invalidate(userId);
    }

    @Test
    @DisplayName("cambiarPassword rechaza contraseña actual incorrecta, repetida o usuario inexistente")
    void cambiarPassword_rechazaCasosInvalidos() {
        UUID userId = UUID.randomUUID();
        UsersEntity usuario = UsersEntity.builder()
                .userId(userId)
                .email("user@test.com")
                .password(HASH_ACTUAL)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(usuario));
        when(passwordEncoder.matches(CONTRASENA_ACTUAL, HASH_ACTUAL)).thenReturn(false);
        BadRequestException errActual = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(userId, new ChangePasswordRequest(CONTRASENA_ACTUAL, CONTRASENA_NUEVA)));
        assertEquals("La contraseña actual es incorrecta", errActual.getMessage());

        when(passwordEncoder.matches(CONTRASENA_ACTUAL, HASH_ACTUAL)).thenReturn(true);
        when(passwordEncoder.matches(CONTRASENA_NUEVA, HASH_ACTUAL)).thenReturn(true);
        BadRequestException errRepetida = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(userId, new ChangePasswordRequest(CONTRASENA_ACTUAL, CONTRASENA_NUEVA)));
        assertEquals("La nueva contraseña debe ser diferente a la actual", errRepetida.getMessage());

        UUID faltante = UUID.randomUUID();
        when(userRepository.findById(faltante)).thenReturn(Optional.empty());
        BadRequestException errNoExiste = assertThrows(BadRequestException.class,
                () -> authService.cambiarPassword(faltante, new ChangePasswordRequest(CONTRASENA_ACTUAL, CONTRASENA_NUEVA)));
        assertEquals("Usuario no encontrado", errNoExiste.getMessage());

        verify(userRepository, never()).save(any(UsersEntity.class));
    }
}
