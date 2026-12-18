package com.zendov.modulos.participantes.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.exceptions.RateLimitExceededException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.RateLimitingService;
import com.zendov.modulos.participantes.dtos.EvaluacionEstadoResponseDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteResponseDTO;
import com.zendov.modulos.participantes.services.ParticipantService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ParticipantControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ParticipantService service;

    @Mock
    private RateLimitingService rateLimitingService;

    private ParticipantController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TenantContext.clear();
        controller = new ParticipantController(service, rateLimitingService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("POST /api/v1/participantes registra con 201 y rechaza respuestas nulas con 400")
    void registrarParticipante() throws Exception {
        UUID id = UUID.randomUUID();
        ParticipanteRegistroDTO validDto = new ParticipanteRegistroDTO(Map.of("nombres", "Ana"), null, false);
        when(service.registrarParticipante(any())).thenReturn(
                new ParticipanteResponseDTO(id, "Ana", "Gomez", "71234567", null, null, "XYZ12345",
                        "PENDIENTE", "PENDIENTE", "PENDIENTE", "PENDIENTE", EstadoGeneralEnum.INSCRITO.name(), null, Map.of()));

        mockMvc.perform(post("/api/v1/participantes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));

        mockMvc.perform(post("/api/v1/participantes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"respuestasDinamicas\":null}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/v1/participantes soporta modo paginado y sin paginar, sin-grupo y sin-habitacion")
    void listarParticipantes() throws Exception {
        when(service.listarTodos()).thenReturn(List.of());
        when(service.listarTodosPaginado(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 20), 0));
        when(service.listarSinGrupo()).thenReturn(List.of());
        when(service.listarSinHabitacion()).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/participantes"))
                .andExpect(status().isOk());
        verify(service).listarTodos();

        mockMvc.perform(get("/api/v1/participantes").param("page", "0").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        verify(service).listarTodosPaginado(any(Pageable.class));

        mockMvc.perform(get("/api/v1/participantes/sin-grupo")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/participantes/sin-habitacion")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("DELETE /{id} y POST /{id}/evaluar-estado delegan correctamente")
    void eliminarYEvaluarEstado() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.evaluarEstado(id)).thenReturn(
                new EvaluacionEstadoResponseDTO(id, EstadoGeneralEnum.CONFIRMADO.name(), false, true, true));

        mockMvc.perform(delete("/api/v1/participantes/{id}", id))
                .andExpect(status().isNoContent());
        verify(service).eliminarParticipante(id);

        mockMvc.perform(post("/api/v1/participantes/{id}/evaluar-estado", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoGeneral").value("CONFIRMADO"));
    }

    @Test
    @DisplayName("S-02: POST /api/v1/participantes aplica rate limiting por IP (10/min) y tenant (60/min)")
    void registrarParticipante_aplicaRateLimitingDualIpYTenant() throws Exception {
        TenantContext.setCurrentTenant("evt_rate_test");
        when(rateLimitingService.resolveClientIp(any())).thenReturn("192.168.1.50");
        UUID id = UUID.randomUUID();
        ParticipanteRegistroDTO validDto = new ParticipanteRegistroDTO(Map.of("nombres", "Ana"), null, false);
        when(service.registrarParticipante(any())).thenReturn(
                new ParticipanteResponseDTO(id, "Ana", "Gomez", "71234567", null, null, "XYZ12345",
                        "PENDIENTE", "PENDIENTE", "PENDIENTE", "PENDIENTE", EstadoGeneralEnum.INSCRITO.name(), null, Map.of()));

        mockMvc.perform(post("/api/v1/participantes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto)))
                .andExpect(status().isCreated());

        verify(rateLimitingService).checkAllowedInMemory("participantes:register:ip:192.168.1.50", 10);
        verify(rateLimitingService).checkAllowedInMemory("participantes:register:tenant:evt_rate_test", 60);
    }

    @Test
    @DisplayName("S-02: POST /api/v1/participantes retorna 429 Too Many Requests con Retry-After cuando excede el límite")
    void registrarParticipante_excedeRateLimit_retorna429() throws Exception {
        TenantContext.setCurrentTenant("evt_rate_test");
        when(rateLimitingService.resolveClientIp(any())).thenReturn("203.0.113.10");
        doThrow(new RateLimitExceededException("Demasiados intentos", 35))
                .when(rateLimitingService).checkAllowedInMemory(eq("participantes:register:ip:203.0.113.10"), anyInt());

        ParticipanteRegistroDTO validDto = new ParticipanteRegistroDTO(Map.of("nombres", "Ana"), null, false);

        mockMvc.perform(post("/api/v1/participantes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validDto)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "35"))
                .andExpect(jsonPath("$.status").value(429));

        verify(service, never()).registrarParticipante(any());
    }
}
