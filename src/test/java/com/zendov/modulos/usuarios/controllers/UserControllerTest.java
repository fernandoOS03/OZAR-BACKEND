package com.zendov.modulos.usuarios.controllers;

import com.zendov.core.config.EstadoUsuarioConverter;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.usuarios.dtos.UserRegisterRequest;
import com.zendov.modulos.usuarios.dtos.UserRegistrationResponse;
import com.zendov.modulos.usuarios.enums.EstadoUsuario;
import com.zendov.modulos.usuarios.services.UserService;
import com.zendov.shared.services.AlmacenamientoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserService userService;
    @Mock
    private AlmacenamientoService almacenamientoService;
    @Mock
    private SecurityHelper securityHelper;

    private RateLimitingService rateLimitingService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        rateLimitingService = spy(new RateLimitingService());
        UserController controller = new UserController(
                userService, almacenamientoService, securityHelper, rateLimitingService);

        DefaultFormattingConversionService conversionService = new DefaultFormattingConversionService();
        conversionService.addConverter(new EstadoUsuarioConverter());

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setConversionService(conversionService)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("A-05: EstadoUsuarioConverter acepta códigos numéricos, nombres enum y rechaza valores inválidos")
    void estadoUsuarioConverter_validaCodigosYNombres() {
        EstadoUsuarioConverter converter = new EstadoUsuarioConverter();

        assertEquals(EstadoUsuario.INACTIVO, converter.convert("0"));
        assertEquals(EstadoUsuario.ACTIVO, converter.convert("1"));
        assertEquals(EstadoUsuario.PENDIENTE, converter.convert("2"));
        assertEquals(EstadoUsuario.BLOQUEADO, converter.convert("3"));
        assertEquals(EstadoUsuario.INACTIVO, converter.convert("INACTIVO"));
        assertEquals(EstadoUsuario.ACTIVO, converter.convert("activo"));

        assertThrows(IllegalArgumentException.class, () -> converter.convert("-1"));
        assertThrows(IllegalArgumentException.class, () -> converter.convert("99"));
        assertThrows(IllegalArgumentException.class, () -> converter.convert("INVALIDO"));
        assertThrows(IllegalArgumentException.class, () -> converter.convert("   "));
    }

    @Test
    @DisplayName("S-06: POST /api/v1/usuarios retorna 202 Accepted sin userId y no reinicia el bucket de email en éxito")
    void registrarUsuario_retorna202YNoReiniciaRateLimitDeEmail() throws Exception {
        when(userService.registrarUsuarioPublico(any(UserRegisterRequest.class)))
                .thenReturn(new UserRegistrationResponse(UserService.REGISTRATION_ACCEPTED_MESSAGE));

        String body = """
                {
                  "nombre": "Lucia",
                  "apellidos": "Torres",
                  "email": "lucia@test.com",
                  "password": "ValidPassword123!"
                }
                """;

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/usuarios")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.message").value(UserService.REGISTRATION_ACCEPTED_MESSAGE))
                    .andExpect(jsonPath("$.userId").doesNotExist())
                    .andExpect(jsonPath("$.id").doesNotExist());
        }

        verify(rateLimitingService, never()).reset(anyString());

        // El sexto intento debe retornar 429 Too Many Requests porque el cubo no se reinicia tras éxito
        mockMvc.perform(post("/api/v1/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("A-05/S-03: PATCH /api/v1/usuarios/{id}/estado acepta códigos numéricos, nombres enum y rechaza valores inválidos con 400")
    void cambiarEstado_aceptaTipadoEstrictoEstadoUsuario() throws Exception {
        UUID userId = UUID.randomUUID();
        when(securityHelper.getCurrentUserId()).thenReturn(userId);

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "0"))
                .andExpect(status().isOk());
        verify(userService).cambiarEstado(userId, EstadoUsuario.INACTIVO);

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "BLOQUEADO"))
                .andExpect(status().isOk());
        verify(userService).cambiarEstado(userId, EstadoUsuario.BLOQUEADO);

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "   "))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "99"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", userId)
                        .param("estado", "DESCONOCIDO"))
                .andExpect(status().isBadRequest());

        verifyNoMoreInteractions(userService);
    }

    @Test
    @DisplayName("A-05: PATCH /api/v1/usuarios/{id}/estado rechaza con 403 si no es el propietario")
    void cambiarEstado_noPropietario_retorna403() throws Exception {
        UUID targetUserId = UUID.randomUUID();
        when(securityHelper.getCurrentUserId()).thenReturn(UUID.randomUUID());

        mockMvc.perform(patch("/api/v1/usuarios/{id}/estado", targetUserId)
                        .param("estado", "INACTIVO"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(userService);
    }
}
