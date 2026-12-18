package com.zendov.modulos.reportes.controllers;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.reportes.dtos.*;
import com.zendov.modulos.reportes.services.ReporteExportService;
import com.zendov.modulos.reportes.services.ReportesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ReportesControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ReportesService reportesService;
    @Mock
    private ReporteExportService reporteExportService;
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @InjectMocks
    private ReportesController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /dashboard/{eventoId} valida ownership y retorna DashboardResponse")
    void obtenerDashboard() throws Exception {
        UUID eventoId = UUID.randomUUID();
        DashboardResponse dashboard = new DashboardResponse(
                new DashboardResumen(12, 8, 4, new BigDecimal("1200.00"), 0.0, 5),
                new DashboardEstados(Map.of(), Map.of(), Map.of(), Map.of(), Map.of()),
                List.of(),
                new DashboardDemografia(List.of(), List.of(), List.of()),
                List.of(),
                List.of(),
                new ReporteModulosDTO(List.of(), List.of(), List.of(), List.of()),
                false
        );
        when(reportesService.obtenerDashboard(eventoId)).thenReturn(dashboard);

        mockMvc.perform(get("/api/v1/reportes/dashboard/{eventoId}", eventoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.totalInscripciones").value(12))
                .andExpect(jsonPath("$.resumen.escaneados").value(5));

        verify(tenantOwnershipGuard, times(1)).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("GET /{eventoId}/catalogo valida ownership y retorna CatalogoReportesResponseDTO")
    void obtenerCatalogo_retorna200() throws Exception {
        UUID eventoId = UUID.randomUUID();
        CatalogoReportesResponseDTO catalogo = new CatalogoReportesResponseDTO(
                eventoId,
                "Evento QA",
                "evento-qa",
                com.zendov.modulos.eventos.enums.EstadoEvento.ACTIVO,
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
        when(reporteExportService.obtenerCatalogo(eventoId)).thenReturn(catalogo);

        mockMvc.perform(get("/api/v1/reportes/{eventoId}/catalogo", eventoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventoId").value(eventoId.toString()))
                .andExpect(jsonPath("$.slug").value("evento-qa"));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
    }
}
