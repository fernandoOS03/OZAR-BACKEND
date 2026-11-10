package com.zendov.modulos.usuarios.services;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.usuarios.dtos.UserListResponse;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserUpdateRequest;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityHelper securityHelper;

    @Transactional
    public UserListResponse registrarUsuarioPublico(UserRegisterRequest dto) {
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
                .estado(EstadoUsuario.ACTIVO.getCodigo())
                .rol("ORGANIZADOR")
                .build();

        UsersEntity savedUser = userRepository.save(newUser);
        return new UserListResponse(
                savedUser.getUserId(),
                savedUser.getNombre(),
                savedUser.getApellidos(),
                savedUser.getEmail(),
                savedUser.getEstado(),
                savedUser.getLogoUrl());
    }

    @Transactional
    public void cambiarEstado(UUID userId, Integer estadoCodigo) {
        assertOwner(userId);
        EstadoUsuario estado = EstadoUsuario.fromCodigo(estadoCodigo);

        UsersEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
        user.setEstado(estado.getCodigo());
        userRepository.save(user);
    }

    public UserListResponse obtenerUsuarioPorId(UUID userId) {
        assertOwner(userId);
        UsersEntity usuario = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));
        return new UserListResponse(
                usuario.getUserId(),
                usuario.getNombre(),
                usuario.getApellidos(),
                usuario.getEmail(),
                usuario.getEstado(),
                usuario.getLogoUrl());
    }

    @Transactional
    public UserListResponse actualizarUsuario(UUID userId, UserUpdateRequest dto) {
        assertOwner(userId);
        UsersEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado con ID: " + userId));

        if (dto.nombre() != null && !dto.nombre().isBlank()) {
            user.setNombre(dto.nombre().trim());
        }
        if (dto.apellidos() != null) {
            user.setApellidos(dto.apellidos().trim());
        }
        if (dto.email() != null && !dto.email().isBlank()) {
            String nuevoEmail = dto.email().trim().toLowerCase();
            if (!nuevoEmail.equalsIgnoreCase(user.getEmail())) {
                userRepository.findByEmail(nuevoEmail).ifPresent(u -> {
                    if (!u.getUserId().equals(userId)) {
                        throw new BadRequestException("El correo ya está en uso por otro usuario");
                    }
                });
                user.setEmail(nuevoEmail);
            }
        }
        // logoUrl eliminado de este DTO (C-01): el logo solo cambia vía
        // POST /api/v1/usuarios/{id}/logo, que valida tipo binario, pertenencia
        // y gestiona el borrado del archivo anterior de forma segura.

        UsersEntity saved = userRepository.save(user);
        return new UserListResponse(
                saved.getUserId(),
                saved.getNombre(),
                saved.getApellidos(),
                saved.getEmail(),
                saved.getEstado(),
                saved.getLogoUrl());
    }

    /**
     * Valida que el usuario autenticado sea el dueño exclusivo de la cuenta indicada (AUTH-11a).
     */
    private void assertOwner(UUID requestedUserId) {
        CustomUserDetails currentUser = securityHelper.getCurrentUser();
        if (currentUser == null || currentUser.getUserId() == null || !currentUser.getUserId().equals(requestedUserId)) {
            throw new AccessDeniedException("Acceso denegado: no tiene permisos para acceder o modificar los datos de otro usuario");
        }
    }
}
