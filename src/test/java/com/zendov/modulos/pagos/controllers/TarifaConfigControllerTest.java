package com.zendov.modulos.pagos.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.pagos.dtos.TarifaResponseDTO;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.shared.enums.MonedasEnum;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class TarifaConfigControllerTest {

    private MockMvc mockMvc;

    @Mock
    private TarifaConfigService service;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private TarifaConfigController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant("evt_tarifas");
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("CRUD /api/v1/tarifas valida ownership, @Valid y delega al servicio")
    void crudTarifas() throws Exception {
        UUID id = UUID.randomUUID();
        TarifaRequestDTO req = new TarifaRequestDTO(
                "General", Map.of(MonedasEnum.PEN, new BigDecimal("100.00")), null, null, true, 0, List.of(), "Base");
        TarifaResponseDTO res = new TarifaResponseDTO(
                id, "General", Map.of(MonedasEnum.PEN, new BigDecimal("100.00")), null, null, true, 0, List.of(), "Base");

        when(service.crearTarifa(any())).thenReturn(res);
        when(service.listarTodas()).thenReturn(List.of(res));
        when(service.actualizarTarifa(eq(id), any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/tarifas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("General"));

        mockMvc.perform(get("/api/v1/tarifas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()));

        mockMvc.perform(put("/api/v1/tarifas/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/tarifas/{id}", id))
                .andExpect(status().isNoContent());

        verify(tenantOwnershipGuard, times(4)).assertCurrentUserOwnsTenant("evt_tarifas");

        mockMvc.perform(post("/api/v1/tarifas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
