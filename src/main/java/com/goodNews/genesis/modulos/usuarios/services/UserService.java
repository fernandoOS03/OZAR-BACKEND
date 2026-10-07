package com.goodNews.genesis.modulos.usuarios.services;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.goodNews.genesis.modulos.auth.dtos.UserResponse;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.modulos.usuarios.entities.UsersEntity;
import com.goodNews.genesis.modulos.usuarios.dtos.UserRegisterRequest;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.usuarios.repositories.UserRepository;

import com.goodNews.genesis.modulos.usuarios.enums.EstadoUsuario;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserResponse registrarUsuarioPublico(UserRegisterRequest dto) {
        String email = dto.email().trim().toLowerCase();

        if (userRepository.findByEmail(email).isPresent()) {
            throw new BadRequestException("El correo ya está registrado");
        }

        UsersEntity newUser = UsersEntity.builder()
                .nombre(dto.nombre().trim())
                .apellidos(dto.apellidos())
                .fechaNacimiento(dto.fechaNacimiento())
                .genero(dto.genero())
                .email(email)
                .password(passwordEncoder.encode(dto.password()))
                .rol("ORGANIZADOR")
                .estado(EstadoUsuario.ACTIVO.getCodigo())
                .build();

        UsersEntity savedUser = userRepository.save(newUser);
        return new UserResponse(
                savedUser.getUserId(),
                savedUser.getNombre(),
                savedUser.getEmail(),
                savedUser.getRol(),
                savedUser.getEstado());
    }

    @Transactional
    public void cambiarEstado(UUID userId, Integer estadoCodigo) {
        EstadoUsuario estado = EstadoUsuario.fromCodigo(estadoCodigo);

        UsersEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
        user.setEstado(estado.getCodigo());
        userRepository.save(user);
    }

    public java.util.List<com.goodNews.genesis.modulos.usuarios.dtos.UserListResponse> listarUsuarios() {
        return userRepository.findAll().stream()
                .map(u -> new com.goodNews.genesis.modulos.usuarios.dtos.UserListResponse(
                        u.getUserId(),
                        u.getNombre(),
                        u.getApellidos(),
                        u.getEmail(),
                        u.getRol(),
                        u.getEstado()))
                .toList();
    }
}
