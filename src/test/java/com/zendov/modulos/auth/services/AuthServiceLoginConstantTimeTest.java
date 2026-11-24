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
import com.zendov.core.exceptions.RateLimitExceededException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceLoginConstantTimeTest {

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

    @BeforeEach
    void setUp() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @Test
    @DisplayName("P-03: Usuario inexistente lanza BadCredentialsException (401) con el mensaje genérico")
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
    @DisplayName("P-03: Correo inexistente y contraseña incorrecta producen la misma excepción y el mismo mensaje")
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
    @DisplayName("P-03: Se aplica un límite por IP sin email (login:ip:{ip}) antes de consultar el usuario")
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
    @DisplayName("P-03: Si se excede el límite por IP se lanza RateLimitExceededException sin consultar el usuario")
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
    @DisplayName("P-03: El límite por IP real bloquea el barrido de correos distintos desde la misma IP")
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
    @DisplayName("B-02: Usuario con estado inactivo (!= 1) ejecuta passwordEncoder y lanza BadCredentialsException (401)")
    void login_usuarioInactivo_ejecutaMatchesYLanzaBadCredentialsException() {
        String email = "inactivo@zendov.com";
        String password = "Password123!";
        String userHash = "$2a$10$realUserHashStoredInDatabaseXYZ123456789";

        UsersEntity usuarioInactivo = UsersEntity.builder()
                .userId(UUID.randomUUID())
                .email(email)
                .password(userHash)
                .estado(0) // Inactivo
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
    @DisplayName("B-02: Contraseña incorrecta lanza BadCredentialsException (401)")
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
    @DisplayName("B-02: Login exitoso retorna token y datos del usuario, y resetea rate limiter")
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
    @DisplayName("B-02: Validaciones Bean Validation en LoginAdminRequestDTO (Size, NotBlank, Email)")
    void validacion_loginAdminRequestDTO() {
        // 1. DTO Válido
        LoginAdminRequestDTO valido = new LoginAdminRequestDTO("admin@zendov.com", "SecurePassword123!");
        Set<ConstraintViolation<LoginAdminRequestDTO>> violations = validator.validate(valido);
        assertTrue(violations.isEmpty(), "Un DTO correcto no debe tener violaciones");

        // 2. Email excediendo 254 caracteres
        String longEmail = "a".repeat(245) + "@zendov.com"; // > 254 chars
        LoginAdminRequestDTO emailDemasiadoLargo = new LoginAdminRequestDTO(longEmail, "Password123!");
        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesEmail = validator.validate(emailDemasiadoLargo);
        assertFalse(violacionesEmail.isEmpty());
        assertTrue(violacionesEmail.stream().anyMatch(v -> v.getPropertyPath().toString().equals("email")));

        // 3. Password excediendo 128 caracteres
        String longPassword = "p".repeat(129);
        LoginAdminRequestDTO passDemasiadoLargo = new LoginAdminRequestDTO("admin@zendov.com", longPassword);
        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesPass = validator.validate(passDemasiadoLargo);
        assertFalse(violacionesPass.isEmpty());
        assertTrue(violacionesPass.stream().anyMatch(v -> v.getPropertyPath().toString().equals("password")));

        // 4. Email en blanco y password en blanco
        LoginAdminRequestDTO blanco = new LoginAdminRequestDTO("", "");
        Set<ConstraintViolation<LoginAdminRequestDTO>> violacionesBlanco = validator.validate(blanco);
        assertEquals(2, violacionesBlanco.size());
    }
}
