package com.zendov.modulos.eventos.controllers;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.dtos.ActualizarBannerRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.services.EventoService;

@ExtendWith(MockitoExtension.class)
class EventoBannerControllerTest {

    private MockMvc mockMvc;

    @Mock
    private EventoService eventoService;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private EventoController eventoController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(eventoController).build();
    }

    @Test
    @DisplayName("PATCH /api/v1/eventos/{id}/banner debe validar ownership y actualizar el banner")
    void testActualizarBannerExitoso() throws Exception {
        UUID eventoId = UUID.randomUUID();
        String nuevaUrl = "https://cdn.zendovevents.com/user/banners/123.webp";

        ActualizarBannerRequestDTO request = new ActualizarBannerRequestDTO(nuevaUrl);

        EventoResponseDTO responseDTO = new EventoResponseDTO();
        responseDTO.setId(eventoId);
        responseDTO.setBannerUrl(nuevaUrl);

        when(eventoService.actualizarBanner(eq(eventoId), eq(nuevaUrl))).thenReturn(responseDTO);

        mockMvc.perform(patch("/api/v1/eventos/{id}/banner", eventoId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventoId.toString()))
                .andExpect(jsonPath("$.bannerUrl").value(nuevaUrl));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
        verify(eventoService).actualizarBanner(eventoId, nuevaUrl);
    }

    @Test
    @DisplayName("PATCH /api/v1/eventos/{id}/banner debe permitir eliminar el banner enviando null")
    void testEliminarBannerConNull() throws Exception {
        UUID eventoId = UUID.randomUUID();
        ActualizarBannerRequestDTO request = new ActualizarBannerRequestDTO(null);

        EventoResponseDTO responseDTO = new EventoResponseDTO();
        responseDTO.setId(eventoId);
        responseDTO.setBannerUrl(null);

        when(eventoService.actualizarBanner(eq(eventoId), eq(null))).thenReturn(responseDTO);

        mockMvc.perform(patch("/api/v1/eventos/{id}/banner", eventoId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventoId.toString()))
                .andExpect(jsonPath("$.bannerUrl").isEmpty());

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
        verify(eventoService).actualizarBanner(eventoId, null);
    }
}
