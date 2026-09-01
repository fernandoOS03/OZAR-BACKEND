package com.goodNews.genesis.modulos.usuarios.services;

import com.goodNews.genesis.modulos.usuarios.dtos.UserRegisterRequest;
import com.goodNews.genesis.modulos.auth.dtos.UserResponse;
import com.goodNews.genesis.modulos.usuarios.dtos.UserListResponse;
import com.goodNews.genesis.modulos.usuarios.entities.UsersEntity;
import com.goodNews.genesis.modulos.usuarios.repositories.UserRepository;
import com.goodNews.genesis.core.exceptions.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserResponse registrarUsuarioPublico(UserRegisterRequest dto) {
        if (userRepository.findByEmail(dto.email()).isPresent()) {
            throw new BadRequestException("El correo ya está registrado");
        }

        UsersEntity newUser = new UsersEntity();
        newUser.setNombre(dto.nombre());
        newUser.setApellidos(dto.apellidos());
        newUser.setFechaNacimiento(dto.fechaNacimiento());
        newUser.setGenero(dto.genero());
        newUser.setEmail(dto.email());
        newUser.setPassword(passwordEncoder.encode(dto.password()));
        newUser.setEstado(1);

        UsersEntity savedUser = userRepository.save(newUser);
        return new UserResponse(
                savedUser.getUserId(),
                savedUser.getNombre(),
                savedUser.getEmail()
        );
    }

    public List<UserListResponse> listarUsuarios() {
        List<UsersEntity> usuarios = userRepository.findAll();
        return usuarios.stream()
                .map(user -> new UserListResponse(
                        user.getUserId(),
                        user.getNombre(),
                        user.getEmail(),
                        user.getEstado()
                ))
                .toList();
    }

    public void cambiarEstado(String email, Integer estado) {
        UsersEntity user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("Usuario no encontrado"));
        user.setEstado(estado);
        userRepository.save(user);
    }
}
