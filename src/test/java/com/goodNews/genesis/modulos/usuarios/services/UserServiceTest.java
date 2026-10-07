package com.goodNews.genesis.modulos.usuarios.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.goodNews.genesis.modulos.usuarios.dtos.UserListResponse;
import com.goodNews.genesis.modulos.usuarios.entities.UsersEntity;
import com.goodNews.genesis.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Test
    void listarUsuarios_retornaUsuariosConIdNoNulo() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        UsersEntity u1 = UsersEntity.builder()
                .userId(id1)
                .nombre("Admin")
                .apellidos("General")
                .email("admin@test.com")
                .rol("ADMIN")
                .estado(1)
                .build();

        UsersEntity u2 = UsersEntity.builder()
                .userId(id2)
                .nombre("Staff")
                .apellidos("User")
                .email("staff@test.com")
                .rol("STAFF")
                .estado(1)
                .build();

        when(userRepository.findAll()).thenReturn(List.of(u1, u2));

        List<UserListResponse> resultado = userService.listarUsuarios();

        assertEquals(2, resultado.size());
        assertNotNull(resultado.get(0).id());
        assertEquals(id1, resultado.get(0).id());
        assertEquals(id1, resultado.get(0).userId());
        assertEquals("Admin", resultado.get(0).nombre());

        assertNotNull(resultado.get(1).id());
        assertEquals(id2, resultado.get(1).id());
    }
}
