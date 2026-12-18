package com.zendov.modulos.pagos.controllers;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.pagos.dtos.KpiCuentaCobroDTO;
import com.zendov.modulos.pagos.dtos.MovimientoArqueoDTO;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.ResumenArqueoDTO;
import com.zendov.modulos.pagos.dtos.TransaccionDTO;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.pagos.services.PayService;
import com.zendov.shared.enums.MetodoPagoEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AccountPayControllerTest {

    private MockMvc mockMvc;

    @Mock
    private PayService payService;

    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant("test-tenant");
        AccountPayController controller = new AccountPayController(payService, tenantOwnershipGuard);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(
                        new org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver(),
                        new org.springframework.data.web.PageableHandlerMethodArgumentResolver()
                )
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("GET /api/v1/pagos/cuentas/kpis retorna KPIs agregados por moneda y valida ownership")
    void obtenerKpis_debeRetornarKpisYValidarOwnership() throws Exception {
        KpiCuentaCobroDTO kpi = new KpiCuentaCobroDTO(
                "USD",
                new BigDecimal("2500.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1500.00"),
                15L,
                0L
        );
        when(payService.obtenerKpisGlobales()).thenReturn(List.of(kpi));

        mockMvc.perform(get("/api/v1/pagos/cuentas/kpis")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].codigoMoneda", is("USD")))
                .andExpect(jsonPath("$[0].totalAsignado", is(2500.00)))
                .andExpect(jsonPath("$[0].totalAbonado", is(1000.00)))
                .andExpect(jsonPath("$[0].saldoPendiente", is(1500.00)))
                .andExpect(jsonPath("$[0].totalCuentas", is(15)));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).obtenerKpisGlobales();
    }

    @Test
    @DisplayName("POST /api/v1/pagos/transacciones/{id}/anular anula la transacción correctamente")
    void anularAbono_debeAnularTransaccionYRetornarOk() throws Exception {
        UUID transaccionId = UUID.randomUUID();
        TransaccionDTO dto = new TransaccionDTO(
                transaccionId,
                new BigDecimal("50.00"),
                "PEN",
                "ABONO",
                EstadoTransaccionEnum.ANULADA,
                "EFECTIVO",
                null,
                null,
                "ANULADA: Error de digitación",
                LocalDateTime.now(),
                null,
                null,
                null,
                null
        );

        when(payService.anularAbono(eq(transaccionId), any(), any())).thenReturn(dto);

        String json = """
                {
                    "motivo": "Error de digitación"
                }
                """;

        mockMvc.perform(post("/api/v1/pagos/transacciones/" + transaccionId + "/anular")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(transaccionId.toString())))
                .andExpect(jsonPath("$.estado", is("ANULADA")))
                .andExpect(jsonPath("$.monto", is(50.00)))
                .andExpect(jsonPath("$.notas", is("ANULADA: Error de digitación")));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).anularAbono(eq(transaccionId), any(), any());
    }

    @Test
    @DisplayName("GET /api/v1/pagos/movimientos retorna página de movimientos con resumen y valida ownership")
    void obtenerMovimientos_debeRetornarPaginaYValidarOwnership() throws Exception {
        UUID transaccionId = UUID.randomUUID();
        UUID canalId = UUID.randomUUID();
        UUID partId = UUID.randomUUID();

        MovimientoArqueoDTO movimiento = new MovimientoArqueoDTO(
                transaccionId,
                LocalDateTime.now(),
                TipoTransaccionEnum.ABONO,
                EstadoTransaccionEnum.ACTIVA,
                new BigDecimal("150.00"),
                "PEN",
                canalId,
                "BCP Soles",
                MetodoPagoEnum.TRANSFERENCIA_BANCARIA,
                "OP-12345",
                "Primer pago",
                null,
                partId,
                "Juan Perez",
                "12345678"
        );

        ResumenArqueoDTO resumen = new ResumenArqueoDTO(
                1L,
                1L,
                0L,
                Map.of("PEN", new BigDecimal("150.00")),
                Map.of("BCP Soles", new BigDecimal("150.00"))
        );

        PaginaMovimientosArqueoDTO pagina = new PaginaMovimientosArqueoDTO(
                List.of(movimiento),
                0,
                20,
                1L,
                1,
                resumen
        );

        when(payService.obtenerMovimientosArqueo(any(), any(), any(), any(), any(), any(), any())).thenReturn(pagina);

        mockMvc.perform(get("/api/v1/pagos/movimientos")
                        .param("search", "Juan")
                        .param("estado", "ACTIVA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido", hasSize(1)))
                .andExpect(jsonPath("$.contenido[0].transaccionId", is(transaccionId.toString())))
                .andExpect(jsonPath("$.contenido[0].participanteNombreCompleto", is("Juan Perez")))
                .andExpect(jsonPath("$.contenido[0].monto", is(150.00)))
                .andExpect(jsonPath("$.resumen.totalTransacciones", is(1)))
                .andExpect(jsonPath("$.resumen.totalAbonosActivos", is(1)))
                .andExpect(jsonPath("$.resumen.totalNetoPorMoneda.PEN", is(150.00)));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).obtenerMovimientosArqueo(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("GET /api/v1/pagos/cuentas/exportar retorna CSV con headers correctos")
    void exportarCuentas_debeRetornarCSVYHeadersCorrectos() throws Exception {
        byte[] csv = "\uFEFF\"Documento\",\"Participante\"\n\"12345678\",\"Juan Perez\"".getBytes(StandardCharsets.UTF_8);
        when(payService.exportarCuentasCSV(any(), any(), any())).thenReturn(csv);

        mockMvc.perform(get("/api/v1/pagos/cuentas/exportar"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=cuentas-cobro.csv"))
                .andExpect(content().bytes(csv));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).exportarCuentasCSV(any(), any(), any());
    }

    @Test
    @DisplayName("GET /api/v1/pagos/movimientos/exportar retorna CSV con headers correctos")
    void exportarMovimientos_debeRetornarCSVYHeadersCorrectos() throws Exception {
        byte[] csv = "\uFEFF\"Fecha Registro\",\"Participante\"\n\"2026-03-01 10:00:00\",\"Juan Perez\"".getBytes(StandardCharsets.UTF_8);
        when(payService.exportarMovimientosCSV(any(), any(), any(), any(), any(), any())).thenReturn(csv);

        mockMvc.perform(get("/api/v1/pagos/movimientos/exportar"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=arqueo-caja.csv"))
                .andExpect(content().bytes(csv));

        verify(tenantOwnershipGuard).assertCurrentUserOwnsTenant("test-tenant");
        verify(payService).exportarMovimientosCSV(any(), any(), any(), any(), any(), any());
    }
}
