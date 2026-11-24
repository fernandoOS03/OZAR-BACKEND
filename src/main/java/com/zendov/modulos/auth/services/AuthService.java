package com.zendov.modulos.auth.services;

import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.auth.dtos.UserResponse;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.core.security.jwt.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class AuthService {
    public static final String DUMMY_HASH = "$2a$10$7EqJtq98hPqEX7fNZaFWoOHi9m3k6fQ2k0n0b1k9k8y6bJ0Y0vC1S";
    public static final String INVALID_CREDENTIALS_MESSAGE = "Usuario o contraseña incorrectos";
    /** Intentos de login por IP y ventana (sin email) para frenar barridos de correos (P-03). */
    public static final int MAX_LOGIN_ATTEMPTS_PER_IP = 20;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final RateLimitingService rateLimitingService;
    private final UserSessionService userSessionService;

    @Autowired
    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            RateLimitingService rateLimitingService,
            UserSessionService userSessionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.rateLimitingService = rateLimitingService;
        this.userSessionService = userSessionService != null ? userSessionService : new UserSessionService(userRepository);
    }

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtUtil jwtUtil,
            RateLimitingService rateLimitingService) {
        this(userRepository, passwordEncoder, jwtUtil, rateLimitingService, new UserSessionService(userRepository));
    }

    public AuthResultDTO login(LoginAdminRequestDTO request) {
        return login(request, "0.0.0.0");
    }

    public AuthResultDTO login(LoginAdminRequestDTO request, String clientIp) {
        String email = (request.email() != null) ? request.email().trim().toLowerCase() : "";
        String ip = (clientIp != null) ? clientIp : "0.0.0.0";
        String rateLimitKey = "login:" + ip + ":" + email;

        // 1. Límite por IP sin email: cada correo nuevo abre un cubo propio en la clave IP+email,
        // así que este límite es el que frena el barrido de correos (P-03). No se reinicia en login exitoso.
        rateLimitingService.checkAllowed("login:ip:" + ip, MAX_LOGIN_ATTEMPTS_PER_IP);

        // 2. Evaluar bloqueo previo por fuerza bruta por IP+email (AUTH-05)
        rateLimitingService.checkAllowed(rateLimitKey);

        UsersEntity usuario = userRepository.findByEmail(email).orElse(null);

        String rawPassword = (request.password() != null) ? request.password() : "";
        String hash = (usuario != null && usuario.getPassword() != null && !usuario.getPassword().isBlank())
                ? usuario.getPassword()
                : DUMMY_HASH;

        // Se ejecuta siempre (hash ficticio si el usuario no existe) para mantener el tiempo constante.
        boolean passwordMatches = passwordEncoder.matches(rawPassword, hash);

        // Usuario inexistente, inactivo o contraseña incorrecta: misma excepción y mismo mensaje (401).
        if (usuario == null || usuario.getEstado() == null || usuario.getEstado() != 1 || !passwordMatches) {
            log.warn("[AuthService] Intento fallido de login para email={} desde IP={}", email, ip);
            throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
        }

        // Éxito: restablecer ventana de rate limiting
        rateLimitingService.reset(rateLimitKey);

        UserResponse datosUsuario = mapToUserResponse(usuario);

        Map<String, Object> datosExtra = new HashMap<>();
        datosExtra.put("userId", usuario.getUserId().toString());
        datosExtra.put("token_type", "USER");
        datosExtra.put("tv", usuario.getTokenVersion() != null ? usuario.getTokenVersion() : 1);

        String token = jwtUtil.generarToken(usuario.getEmail(), datosExtra);

        return new AuthResultDTO(token, datosUsuario);
    }

    @Transactional
    public void cambiarPassword(UUID userId, ChangePasswordRequest request) {
        if (userId == null) {
            throw new BadRequestException("ID de usuario no proporcionado");
        }

        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new BadRequestException("Usuario no encontrado"));

        if (!passwordEncoder.matches(request.currentPassword(), usuario.getPassword())) {
            log.warn("[AuthService] Cambio de contraseña rechazado para userId={}: contraseña actual inválida", userId);
            throw new BadRequestException("La contraseña actual es incorrecta");
        }

        if (passwordEncoder.matches(request.newPassword(), usuario.getPassword())) {
            throw new BadRequestException("La nueva contraseña debe ser diferente a la actual");
        }

        // Incremento de token_version para revocar todas las sesiones previas del usuario (M-16)
        int currentVersion = usuario.getTokenVersion() != null ? usuario.getTokenVersion() : 1;
        usuario.setTokenVersion(currentVersion + 1);
        usuario.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(usuario);

        if (userSessionService != null) {
            userSessionService.invalidate(userId);
        }
    }

    public UserResponse getUserById(UUID userId) {
        if (userId == null) {
            throw new BadRequestException("ID de usuario no proporcionado");
        }
        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new BadRequestException("Usuario no encontrado"));
        return mapToUserResponse(usuario);
    }

    private UserResponse mapToUserResponse(UsersEntity usuario) {
        String nombreCompleto = usuario.getNombre();
        if (usuario.getApellidos() != null && !usuario.getApellidos().isBlank()) {
            nombreCompleto = (usuario.getNombre() + " " + usuario.getApellidos()).trim();
        }
        return new UserResponse(
                usuario.getUserId(),
                nombreCompleto,
                usuario.getNombre(),
                usuario.getApellidos(),
                usuario.getEmail(),
                usuario.getEstado(),
                usuario.getLogoUrl());
    }
}
