package com.zendov.modulos.auth.services;

import com.zendov.core.security.RateLimitingService;
import com.zendov.modulos.auth.dtos.AuthResultDTO;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.auth.dtos.UserResponse;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.core.security.jwt.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final RateLimitingService rateLimitingService;

    public AuthResultDTO login(LoginAdminRequestDTO request) {
        return login(request, "0.0.0.0");
    }

    public AuthResultDTO login(LoginAdminRequestDTO request, String clientIp) {
        String email = (request.email() != null) ? request.email().trim().toLowerCase() : "";
        String rateLimitKey = "login:" + (clientIp != null ? clientIp : "0.0.0.0") + ":" + email;

        // 1. Evaluar bloqueo previo por fuerza bruta (AUTH-05)
        rateLimitingService.checkAllowed(rateLimitKey);

        UsersEntity usuario = userRepository.findByEmail(email).orElse(null);

        // Validación unificada contra enumeración y cuenta inactiva (LEAK-03, AUTH-15)
        if (usuario == null || usuario.getEstado() == null || usuario.getEstado() != 1
                || !passwordEncoder.matches(request.password(), usuario.getPassword())) {
            rateLimitingService.recordFailure(rateLimitKey);
            log.warn("[AuthService] Intento fallido de login para email={} desde IP={}", email, clientIp);
            throw new BadRequestException("Credenciales inválidas");
        }

        // Éxito: restablecer ventana de rate limiting
        rateLimitingService.reset(rateLimitKey);

        UserResponse datosUsuario = mapToUserResponse(usuario);

        Map<String, Object> datosExtra = new HashMap<>();
        datosExtra.put("userId", usuario.getUserId().toString());
        datosExtra.put("token_type", "USER");

        String token = jwtUtil.generarToken(usuario.getEmail(), datosExtra);

        return new AuthResultDTO(token, datosUsuario);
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
