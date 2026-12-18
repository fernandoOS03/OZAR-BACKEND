package com.zendov.modulos.scanner.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.scanner.dtos.EscaneoSyncItemDTO;
import com.zendov.modulos.scanner.dtos.SyncDownloadResponseDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadRequestDTO;
import com.zendov.modulos.scanner.dtos.SyncUploadResponseDTO;
import com.zendov.modulos.scanner.services.SyncService;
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

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class SyncControllerTest {

    private MockMvc mockMvc;

    @Mock
    private SyncService syncService;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private SyncController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/scanner/sync/upload procesa lote y rechaza lista vacía")
    void uploadEscaneosBatch() throws Exception {
        UUID beneficioId = UUID.randomUUID();
        SyncUploadRequestDTO req = new SyncUploadRequestDTO(
                List.of(new EscaneoSyncItemDTO(UUID.randomUUID().toString(), System.currentTimeMillis(), beneficioId, null, "dev-1")),
                "dev-1");
        when(syncService.procesarLoteEscaneos(any()))
                .thenReturn(new SyncUploadResponseDTO(1, 0, List.of()));

        mockMvc.perform(post("/api/v1/scanner/sync/upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmados").value(1));

        mockMvc.perform(post("/api/v1/scanner/sync/upload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"escaneos\":[],\"deviceId\":\"dev-1\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/v1/scanner/sync/download/{eventoId} valida ownership y delega paginación/delta")
    void downloadEstado() throws Exception {
        UUID eventoId = UUID.randomUUID();
        when(syncService.descargarEstadoConsolidado(eventoId, 1000L, 0, 50))
                .thenReturn(new SyncDownloadResponseDTO(List.of(), 0, 2000L, eventoId, List.of(), false, 0, 50, false));

        mockMvc.perform(get("/api/v1/scanner/sync/download/{eventoId}", eventoId)
                        .param("since", "1000")
                        .param("page", "0")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timestampServidor").value(2000L));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
    }
}
