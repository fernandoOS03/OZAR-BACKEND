package com.zendov.modulos.pagos.controllers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.pagos.dtos.CanalPagoDTO;
import com.zendov.modulos.pagos.dtos.CanalPagoRequestDTO;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.services.CanalPagoService;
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

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CanalPagoControllerTest {

    private MockMvc mockMvc;

    @Mock
    private CanalPagoService service;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private CanalPagoController controller;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        doNothing().when(tenantOwnershipGuard).assertCurrentUserOwnsTenant(any());
    }

    @Test
    @DisplayName("GET /api/v1/pagos/canales - Debe listar todos los canales")
    void debeListarCanales() throws Exception {
        UUID id = UUID.randomUUID();
        CanalPagoDTO dto = new CanalPagoDTO(
                id, TipoMetodoPago.TRANSFERENCIA_BANCARIA, "BCP", true, false, LocalDateTime.now());

        when(service.listarTodos()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/pagos/canales"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nombre", is("BCP")))
                .andExpect(jsonPath("$[0].tipo", is("TRANSFERENCIA_BANCARIA")))
                .andExpect(jsonPath("$[0].activo", is(true)));
    }

    @Test
    @DisplayName("POST /api/v1/pagos/canales - Debe crear un canal")
    void debeCrearCanal() throws Exception {
        UUID id = UUID.randomUUID();
        CanalPagoRequestDTO request = new CanalPagoRequestDTO(TipoMetodoPago.BILLETERA_DIGITAL, "Yape", true);
        CanalPagoDTO response = new CanalPagoDTO(
                id, TipoMetodoPago.BILLETERA_DIGITAL, "Yape", true, false, LocalDateTime.now());

        when(service.crear(any(CanalPagoRequestDTO.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/pagos/canales")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", is(id.toString())))
                .andExpect(jsonPath("$.nombre", is("Yape")));
    }

    @Test
    @DisplayName("PUT /api/v1/pagos/canales/{id} - Debe actualizar un canal")
    void debeActualizarCanal() throws Exception {
        UUID id = UUID.randomUUID();
        CanalPagoRequestDTO request = new CanalPagoRequestDTO(TipoMetodoPago.BILLETERA_DIGITAL, "Plin", false);
        CanalPagoDTO response = new CanalPagoDTO(
                id, TipoMetodoPago.BILLETERA_DIGITAL, "Plin", false, false, LocalDateTime.now());

        when(service.actualizar(eq(id), any(CanalPagoRequestDTO.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/pagos/canales/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre", is("Plin")))
                .andExpect(jsonPath("$.activo", is(false)));
    }
}
