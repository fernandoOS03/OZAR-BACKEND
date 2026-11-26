package com.zendov.modulos.eventos.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.dtos.ActualizarBannerRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormularioPublicoResponseDTO;
import com.zendov.modulos.eventos.services.EventoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class EventoControllerTest {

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
        mockMvc = MockMvcBuilders.standaloneSetup(eventoController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/eventos y /{id} validan ownership y retornan DTOs")
    void listarYObtenerEvento() throws Exception {
        UUID eventoId = UUID.randomUUID();
        EventoResponseDTO dto = new EventoResponseDTO();
        dto.setId(eventoId);
        dto.setNombre("Congreso");
        dto.setSlug("congreso-2026");

        when(eventoService.obtenerTodosLosEventos()).thenReturn(List.of(dto));
        when(eventoService.obtenerEventoPorId(eventoId)).thenReturn(dto);
        when(eventoService.obtenerEventoPorIdBasico(eventoId)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/eventos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("congreso-2026"));

        mockMvc.perform(get("/api/v1/eventos/{id}", eventoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventoId.toString()));

        mockMvc.perform(get("/api/v1/eventos/{id}/basico", eventoId))
                .andExpect(status().isOk());

        verify(tenantOwnershipGuard, times(2)).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("POST /api/v1/eventos (JSON y Multipart) crean evento con 201")
    void crearEventoJsonYMultipart() throws Exception {
        UUID eventoId = UUID.randomUUID();
        EventoRequestDTO req = new EventoRequestDTO();
        req.setNombre("Evento Nuevo");
        req.setSlug("evento-nuevo");

        EventoResponseDTO res = new EventoResponseDTO();
        res.setId(eventoId);
        res.setSlug("evento-nuevo");

        when(eventoService.crearEvento(any(EventoRequestDTO.class))).thenReturn(res);
        when(eventoService.crearEvento(any(EventoRequestDTO.class), any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/eventos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("evento-nuevo"));

        MockMultipartFile eventoPart = new MockMultipartFile(
                "evento", "", MediaType.APPLICATION_JSON_VALUE,
                objectMapper.writeValueAsBytes(req));
        MockMultipartFile bannerPart = new MockMultipartFile(
                "banner", "banner.png", MediaType.IMAGE_PNG_VALUE, "img".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/v1/eventos")
                        .file(eventoPart)
                        .file(bannerPart))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(eventoId.toString()));
    }

    @Test
    @DisplayName("PUT /{id}, DELETE /{id}, endpoints públicos por slug y form-config")
    void editarEliminarYEndpointsPublicos() throws Exception {
        UUID eventoId = UUID.randomUUID();
        EventoRequestDTO req = new EventoRequestDTO();
        req.setNombre("Editado");
        req.setSlug("evento-editado");
        EventoResponseDTO res = new EventoResponseDTO();
        res.setId(eventoId);
        res.setNombre("Editado");

        when(eventoService.editarEvento(eq(eventoId), any())).thenReturn(res);
        when(eventoService.obtenerEventoPorSlug("evento-editado")).thenReturn(res);
        when(eventoService.obtenerFormularioPublico("evento-editado"))
                .thenReturn(new FormularioPublicoResponseDTO(eventoId, "evento-editado", List.of(), null, null, "Editado"));

        mockMvc.perform(put("/api/v1/eventos/{id}", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Editado"));

        mockMvc.perform(delete("/api/v1/eventos/{id}", eventoId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/eventos/slug/{slug}", "evento-editado"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/eventos/slug/{slug}/formulario", "evento-editado"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("evento-editado"));

        mockMvc.perform(put("/api/v1/eventos/{id}/form-config", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(tenantOwnershipGuard, times(3)).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("PATCH /api/v1/eventos/{id}/banner valida ownership y permite actualizar o eliminar banner")
    void actualizarBanner() throws Exception {
        UUID eventoId = UUID.randomUUID();
        String nuevaUrl = "https://cdn.zendovevents.com/user/banners/123.webp";

        EventoResponseDTO dtoConBanner = new EventoResponseDTO();
        dtoConBanner.setId(eventoId);
        dtoConBanner.setBannerUrl(nuevaUrl);
        when(eventoService.actualizarBanner(eventoId, nuevaUrl)).thenReturn(dtoConBanner);

        mockMvc.perform(patch("/api/v1/eventos/{id}/banner", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ActualizarBannerRequestDTO(nuevaUrl))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bannerUrl").value(nuevaUrl));

        EventoResponseDTO dtoSinBanner = new EventoResponseDTO();
        dtoSinBanner.setId(eventoId);
        when(eventoService.actualizarBanner(eventoId, null)).thenReturn(dtoSinBanner);

        mockMvc.perform(patch("/api/v1/eventos/{id}/banner", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ActualizarBannerRequestDTO(null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bannerUrl").isEmpty());

        verify(tenantOwnershipGuard, times(2)).assertCurrentUserOwnsEvento(eventoId);
    }
}
