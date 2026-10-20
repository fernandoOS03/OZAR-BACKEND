package com.zendov.modulos.usuarios.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.usuarios.dtos.UserListResponse;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private SecurityHelper securityHelper;

    @InjectMocks
    private UserService userService;

    @Test
    void obtenerUsuarioPorId_retornaUsuarioConIdNoNulo() {
        UUID id1 = UUID.randomUUID();

        UsersEntity u1 = UsersEntity.builder()
                .userId(id1)
                .nombre("Admin")
                .apellidos("General")
                .email("admin@test.com")
                .estado(1)
                .build();

        CustomUserDetails userDetails = mock(CustomUserDetails.class);
        when(userDetails.getUserId()).thenReturn(id1);
        when(securityHelper.getCurrentUser()).thenReturn(userDetails);
        when(userRepository.findById(id1)).thenReturn(Optional.of(u1));

        UserListResponse resultado = userService.obtenerUsuarioPorId(id1);

        assertNotNull(resultado);
        assertEquals(id1, resultado.userId());
        assertEquals("Admin", resultado.nombre());
        assertEquals("General", resultado.apellidos());
        assertEquals("Admin General", resultado.name());
    }
}
