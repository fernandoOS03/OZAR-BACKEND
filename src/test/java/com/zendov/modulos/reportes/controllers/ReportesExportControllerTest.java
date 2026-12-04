package com.zendov.modulos.reportes.controllers;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.enums.EstadoEvento;
import com.zendov.modulos.reportes.dtos.CatalogoReportesResponseDTO;
import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.DefinicionReporteDTO;
import com.zendov.modulos.reportes.dtos.FiltroReporteRequest;
import com.zendov.modulos.reportes.dtos.IndicadorReporteDTO;
import com.zendov.modulos.reportes.dtos.ReporteExportResult;
import com.zendov.modulos.reportes.dtos.VistaPreviaReporteResponseDTO;
import com.zendov.modulos.reportes.enums.CategoriaReporteEnum;
import com.zendov.modulos.reportes.enums.FormatoReporteEnum;
import com.zendov.modulos.reportes.enums.TipoDatoColumnaEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import com.zendov.modulos.reportes.services.ReporteExportService;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ReportesExportControllerTest {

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
    @DisplayName("GET /{eventoId}/catalogo retorna catálogo dinámico verificando ownership")
    void obtenerCatalogo() throws Exception {
        UUID eventoId = UUID.randomUUID();
        CatalogoReportesResponseDTO dto = new CatalogoReportesResponseDTO(
                eventoId,
                "Campamento 2026",
                "campamento-2026",
                EstadoEvento.FINALIZADO,
                List.of(new DefinicionReporteDTO(
                        TipoReporteEnum.ASISTENTES,
                        "Asistentes",
                        CategoriaReporteEnum.GENERAL,
                        42L,
                        List.of("search", "estadoGeneral"),
                        List.of(new ColumnaReporteDTO("nombres", "Nombres", true, "left", TipoDatoColumnaEnum.TEXTO, false))
                )),
                List.of(),
                List.of(),
                List.of()
        );
        when(reporteExportService.obtenerCatalogo(eventoId)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/reportes/{eventoId}/catalogo", eventoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventoId").value(eventoId.toString()))
                .andExpect(jsonPath("$.estadoEvento").value("FINALIZADO"))
                .andExpect(jsonPath("$.reportes[0].tipo").value("ASISTENTES"));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("GET /{eventoId}/vista-previa pasa filtros tipados y columnas repetidas al servicio")
    void obtenerVistaPreviaConFiltrosTipados() throws Exception {
        UUID eventoId = UUID.randomUUID();
        VistaPreviaReporteResponseDTO preview = new VistaPreviaReporteResponseDTO(
                TipoReporteEnum.PAGOS,
                "Cuentas y Pagos",
                List.of(new ColumnaReporteDTO("nombreCompleto", "Asistente", true, "left", TipoDatoColumnaEnum.TEXTO, false)),
                List.of(new IndicadorReporteDTO("total", "Cuentas", "5")),
                List.of(Map.of("nombreCompleto", "Ana Pérez")),
                0,
                25,
                1L,
                1
        );
        when(reporteExportService.obtenerVistaPrevia(eq(eventoId), eq(TipoReporteEnum.PAGOS), any(), eq(0), eq(25)))
                .thenReturn(preview);

        mockMvc.perform(get("/api/v1/reportes/{eventoId}/vista-previa", eventoId)
                        .param("tipo", "PAGOS")
                        .param("sinTarifa", "true")
                        .param("columnas", "nombreCompleto")
                        .param("columnas", "estadoPago"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("PAGOS"))
                .andExpect(jsonPath("$.totalRegistros").value(1));

        ArgumentCaptor<FiltroReporteRequest> captor = ArgumentCaptor.forClass(FiltroReporteRequest.class);
        verify(reporteExportService).obtenerVistaPrevia(eq(eventoId), eq(TipoReporteEnum.PAGOS), captor.capture(), eq(0), eq(25));
        FiltroReporteRequest captured = captor.getValue();
        assertEquals(Boolean.TRUE, captured.sinTarifa());
        assertNull(captured.estadosPago());
        assertEquals(List.of("nombreCompleto", "estadoPago"), captured.columnas());
    }

    @Test
    @DisplayName("GET /{eventoId}/vista-previa acepta múltiples estadoGeneral y estadoPago combinados con sinTarifa")
    void obtenerVistaPreviaConMultiplesEstadosCombinados() throws Exception {
        UUID eventoId = UUID.randomUUID();
        VistaPreviaReporteResponseDTO preview = new VistaPreviaReporteResponseDTO(
                TipoReporteEnum.CONSOLIDADO,
                "Consolidado del Evento",
                List.of(),
                List.of(),
                List.of(),
                0,
                25,
                0L,
                0
        );
        when(reporteExportService.obtenerVistaPrevia(eq(eventoId), eq(TipoReporteEnum.CONSOLIDADO), any(), eq(0), eq(25)))
                .thenReturn(preview);

        mockMvc.perform(get("/api/v1/reportes/{eventoId}/vista-previa", eventoId)
                        .param("tipo", "CONSOLIDADO")
                        .param("estadoGeneral", EstadoGeneralEnum.CONFIRMADO.name())
                        .param("estadoGeneral", EstadoGeneralEnum.COMPLETADO.name())
                        .param("estadoPago", EstadoPagoEnum.PARCIAL.name())
                        .param("estadoPago", EstadoPagoEnum.COMPLETADO.name())
                        .param("sinTarifa", "true"))
                .andExpect(status().isOk());

        ArgumentCaptor<FiltroReporteRequest> captor = ArgumentCaptor.forClass(FiltroReporteRequest.class);
        verify(reporteExportService).obtenerVistaPrevia(eq(eventoId), eq(TipoReporteEnum.CONSOLIDADO), captor.capture(), eq(0), eq(25));
        FiltroReporteRequest captured = captor.getValue();
        assertEquals(List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO), captured.estadosGenerales());
        assertEquals(List.of(EstadoPagoEnum.PARCIAL, EstadoPagoEnum.COMPLETADO), captured.estadosPago());
        assertEquals(Boolean.TRUE, captured.sinTarifa());
    }

    @Test
    @DisplayName("GET /{eventoId}/exportar descarga archivo con Content-Type y Content-Disposition")
    void exportarArchivo() throws Exception {
        UUID eventoId = UUID.randomUUID();
        byte[] content = "<reporte/>".getBytes(StandardCharsets.UTF_8);
        when(reporteExportService.exportar(eq(eventoId), eq(TipoReporteEnum.PAGOS), eq(FormatoReporteEnum.XML), any()))
                .thenReturn(new ReporteExportResult(content, "reporte-evento-pagos.xml", "application/xml; charset=UTF-8"));

        mockMvc.perform(get("/api/v1/reportes/{eventoId}/exportar", eventoId)
                        .param("tipo", "PAGOS")
                        .param("formato", "XML")
                        .param("estadoPago", EstadoPagoEnum.COMPLETADO.name()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("reporte-evento-pagos.xml")))
                .andExpect(content().bytes(content));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsEvento(eventoId);
    }

    @Test
    @DisplayName("Rechaza con 400 Bad Request cuando estadoPago recibe SIN_TARIFA fuera del enum")
    void rechazaEstadoPagoInvalido() throws Exception {
        UUID eventoId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/reportes/{eventoId}/vista-previa", eventoId)
                        .param("tipo", "PAGOS")
                        .param("estadoPago", "SIN_TARIFA"))
                .andExpect(status().isBadRequest());
    }
}
