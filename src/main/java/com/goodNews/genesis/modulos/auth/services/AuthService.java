package com.goodNews.genesis.modulos.auth.services;

import com.goodNews.genesis.modulos.auth.dtos.AuthResultDTO;
import com.goodNews.genesis.modulos.auth.dtos.LoginAdminRequestDTO;
import com.goodNews.genesis.modulos.auth.dtos.UserResponse;
import com.goodNews.genesis.modulos.usuarios.entities.UsersEntity;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.modulos.usuarios.repositories.UserRepository;
import com.goodNews.genesis.core.security.jwt.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthResultDTO login(LoginAdminRequestDTO request) {
        UsersEntity usuario = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new BadRequestException("Usuario no encontrado"));

        if (!passwordEncoder.matches(request.password(), usuario.getPassword())) {
            throw new BadRequestException("Contraseña Incorrecta");
        }

        UserResponse datosUsuario = mapToUserResponse(usuario);

        Map<String, Object> datosExtra = new HashMap<>();
        datosExtra.put("userId", usuario.getUserId().toString());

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
        return new UserResponse(
                usuario.getUserId(),
                usuario.getNombre(),
                usuario.getEmail(),
                usuario.getRol(),
                usuario.getEstado(),
                usuario.getLogoUrl()
        );
    }
}
