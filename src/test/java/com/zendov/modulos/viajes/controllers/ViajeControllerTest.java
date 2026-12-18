package com.zendov.modulos.viajes.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.exceptions.RateLimitExceededException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.aspects.ModuleGuardAspect;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.modulos.viajes.services.ViajeService;
import com.zendov.shared.enums.ModuloEnum;

@ExtendWith(MockitoExtension.class)
class ViajeControllerTest {

        private MockMvc mockMvc;

        @Mock
        private ViajeService viajeService;

        @Mock
        private EventModuleCapabilityService moduleCapabilityService;

        @Mock
        private RateLimitingService rateLimitingService;

        private ObjectMapper objectMapper;

        @BeforeEach
        void setUp() {
                TenantContext.setCurrentTenant("evt_viajes_test");
                ViajeController targetController = new ViajeController(viajeService, rateLimitingService);

                AspectJProxyFactory factory = new AspectJProxyFactory(targetController);
                factory.addAspect(new ModuleGuardAspect(moduleCapabilityService));
                ViajeController proxyController = factory.getProxy();

                mockMvc = MockMvcBuilders.standaloneSetup(proxyController)
                                .setControllerAdvice(new GlobalExceptionHandler())
                                .build();

                objectMapper = new ObjectMapper();
                objectMapper.registerModule(new JavaTimeModule());
        }

        @AfterEach
        void tearDown() {
                TenantContext.clear();
        }

        @Test
        @DisplayName("POST /api/v1/viajes/verificar rechaza con 403 Forbidden cuando el módulo VIAJES está desactivado")
        void verificarCodigo_ModuloDesactivado_Retorna403() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(false);

                VerificarViajeDTO request = new VerificarViajeDTO("12345678", "VIAJE-001");

                mockMvc.perform(post("/api/v1/viajes/verificar")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isForbidden())
                                .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("PATCH /api/v1/viajes/{id} rechaza con 403 Forbidden cuando el módulo VIAJES está desactivado")
        void actualizarViaje_ModuloDesactivado_Retorna403() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(false);

                UUID participanteId = UUID.randomUUID();
                ActualizarViajeDTO request = new ActualizarViajeDTO(
                                "12345678",
                                "VIAJE-001",
                                MedTransporteEnum.AEREO,
                                "LATAM",
                                "LA123",
                                LocalDateTime.now().plusDays(5),
                                LocalDateTime.now().plusDays(10),
                                "https://bucket.com/boleto.pdf",
                                "Aeropuerto Jorge Chávez");

                mockMvc.perform(patch("/api/v1/viajes/{id}", participanteId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isForbidden())
                                .andExpect(jsonPath("$.status").value(403));
        }

        @Test
        @DisplayName("POST /api/v1/viajes/verificar procesa exitosamente y aplica rate limiting en 3 dimensiones (C-03)")
        void verificarCodigo_ModuloActivo_AplicaRateLimiting_Retorna200() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(true);
                when(rateLimitingService.resolveClientIp(any())).thenReturn("192.168.1.100");

                UUID participanteId = UUID.randomUUID();
                VerificarViajeDTO request = new VerificarViajeDTO("12345678", "VIAJE-001");
                VerificacionResponseDTO response = new VerificacionResponseDTO(participanteId, "Carlos Santana");

                when(viajeService.verificarCodigoViaje(any(VerificarViajeDTO.class))).thenReturn(response);

                mockMvc.perform(post("/api/v1/viajes/verificar")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.participanteId").value(participanteId.toString()))
                                .andExpect(jsonPath("$.nombres").value("Carlos Santana"));

                verify(rateLimitingService).checkAllowed("viaje:verify:ip:192.168.1.100", 10);
                verify(rateLimitingService).checkAllowed(
                                org.mockito.ArgumentMatchers.matches("^viaje:verify:doc:[0-9a-f]{16}:192\\.168\\.1\\.100$"),
                                eq(5));
                verify(rateLimitingService).checkAllowed("viaje:verify:tenant:evt_viajes_test", 120);
                verify(viajeService).verificarCodigoViaje(any(VerificarViajeDTO.class));
        }

        @Test
        @DisplayName("POST /api/v1/viajes/verificar retorna 429 Too Many Requests cuando se excede el rate limit (C-03)")
        void verificarCodigo_ExcedeRateLimit_Retorna429() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(true);
                when(rateLimitingService.resolveClientIp(any())).thenReturn("200.1.2.3");
                doThrow(new RateLimitExceededException("Demasiados intentos. Por favor espere 45 segundos.", 45))
                                .when(rateLimitingService).checkAllowed(eq("viaje:verify:ip:200.1.2.3"), anyInt());

                VerificarViajeDTO request = new VerificarViajeDTO("12345678", "VIAJE-001");

                mockMvc.perform(post("/api/v1/viajes/verificar")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isTooManyRequests())
                                .andExpect(header().string("Retry-After", "45"))
                                .andExpect(jsonPath("$.status").value(429));
        }

        @Test
        @DisplayName("PATCH /api/v1/viajes/{id} procesa exitosamente cuando el módulo VIAJES está activo")
        void actualizarViaje_ModuloActivo_Retorna200() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(true);
                when(rateLimitingService.resolveClientIp(any())).thenReturn("127.0.0.1");

                UUID participanteId = UUID.randomUUID();
                ActualizarViajeDTO request = new ActualizarViajeDTO(
                                "12345678",
                                "VIAJE-001",
                                MedTransporteEnum.AEREO,
                                "LATAM",
                                "LA123",
                                LocalDateTime.now().plusDays(5),
                                LocalDateTime.now().plusDays(10),
                                "https://bucket.com/boleto.pdf",
                                "Aeropuerto Jorge Chávez");

                when(viajeService.actualizarViajeParticipante(any(ActualizarViajeDTO.class), eq(participanteId)))
                                .thenReturn(request);

                mockMvc.perform(patch("/api/v1/viajes/{id}", participanteId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.empresaTransporte").value("LATAM"))
                                .andExpect(jsonPath("$.nroVuelo").value("LA123"));

                verify(viajeService).actualizarViajeParticipante(any(ActualizarViajeDTO.class), eq(participanteId));
        }

        @Test
        @DisplayName("Retrocompatibilidad: POST /api/v1/viaje/verificar y /api/v1/participantes/viaje/verificar funcionan correctamente")
        void verificarCodigo_RutasRetrocompatibles_Retorna200() throws Exception {
                when(moduleCapabilityService.isCurrentTenantModuleEnabled(ModuloEnum.VIAJES)).thenReturn(true);

                UUID participanteId = UUID.randomUUID();
                VerificarViajeDTO request = new VerificarViajeDTO("12345678", "VIAJE-001");
                VerificacionResponseDTO response = new VerificacionResponseDTO(participanteId, "Carlos Santana");

                when(viajeService.verificarCodigoViaje(any(VerificarViajeDTO.class))).thenReturn(response);

                mockMvc.perform(post("/api/v1/viaje/verificar")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.participanteId").value(participanteId.toString()));

                mockMvc.perform(post("/api/v1/participantes/viaje/verificar")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.participanteId").value(participanteId.toString()));
        }
}
