package com.zendov.modulos.scanner.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.*;
import com.zendov.modulos.scanner.services.EscaneoService;
import com.zendov.modulos.scanner.services.StaffService;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ScannerControllerTest {

    private MockMvc mockMvc;

    @Mock
    private StaffService staffService;
    @Mock
    private EscaneoService escaneoService;
    @Mock
    private RateLimitingService rateLimitingService;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private ScannerController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/scanner/auth autentica staff con PIN de 8 dígitos")
    void loginStaff() throws Exception {
        UUID eventoId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        when(rateLimitingService.resolveClientIp(any())).thenReturn("10.0.0.5");
        when(staffService.login(any(StaffLoginRequestDTO.class), eq("10.0.0.5")))
                .thenReturn(new StaffLoginResponseDTO(
                        "staff.jwt",
                        new StaffLoginResponseDTO.StaffInfoDTO(
                                staffId,
                                "Juan Staff",
                                "12345678",
                                new StaffLoginResponseDTO.EventoInfoDTO(eventoId, "Evento", "evento", "evt_x"))));

        mockMvc.perform(post("/api/v1/scanner/auth")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StaffLoginRequestDTO("12345678", "12345678"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("staff.jwt"));

        mockMvc.perform(post("/api/v1/scanner/auth")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentoIdentidad\":\"12345678\",\"pinAcceso\":\"123\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Gestión de staff por evento valida ownership en creación, listado, regeneración de PIN y estado")
    void gestionStaffConOwnership() throws Exception {
        UUID eventoId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();

        when(staffService.crearStaff(eq(eventoId), any()))
                .thenReturn(new CrearStaffResponseDTO(staffId, "Juan", "12345678", "87654321", eventoId, "Evento"));
        when(staffService.listarStaffPorEvento(eventoId)).thenReturn(List.of());
        when(staffService.regenerarPin(eventoId, staffId))
                .thenReturn(new CrearStaffResponseDTO(staffId, "Juan", "12345678", "11223344", eventoId, "Evento"));
        when(staffService.cambiarEstado(eventoId, staffId, false))
                .thenReturn(new StaffResponseDTO(staffId, "Juan", "12345678", false, eventoId, "Evento"));

        mockMvc.perform(post("/api/v1/scanner/eventos/{eventoId}/staff", eventoId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CrearStaffRequestDTO("12345678", "Juan"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pinGenerado").value("87654321"));

        mockMvc.perform(get("/api/v1/scanner/eventos/{eventoId}/staff", eventoId))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/scanner/eventos/{eventoId}/staff/{staffId}/regenerar-pin", eventoId, staffId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinGenerado").value("11223344"));

        mockMvc.perform(patch("/api/v1/scanner/eventos/{eventoId}/staff/{staffId}/estado", eventoId, staffId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activo\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estadoActivo").value(false));

        verify(tenantOwnershipGuard, times(4)).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("POST /api/v1/scanner/escaneos registra escaneo y valida DTO")
    void registrarEscaneo() throws Exception {
        UUID beneficioId = UUID.randomUUID();
        UUID participanteId = UUID.randomUUID();
        when(escaneoService.registrarEscaneo(any()))
                .thenReturn(new RegistrarEscaneoResponseDTO(
                        UUID.randomUUID(),
                        participanteId,
                        "Ana",
                        "71234567",
                        beneficioId,
                        "Ingreso",
                        false,
                        "Registrado",
                        LocalDateTime.now(),
                        "Juan Staff"));

        RegistrarEscaneoRequestDTO req = new RegistrarEscaneoRequestDTO(beneficioId, null, null, participanteId);
        mockMvc.perform(post("/api/v1/scanner/escaneos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mensaje").value("Registrado"));
    }
}
