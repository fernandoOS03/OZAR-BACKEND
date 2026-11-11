package com.zendov.modulos.reportes.services;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.reportes.dtos.*;
import com.zendov.modulos.reportes.repositories.DashboardQueryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.QueryTimeoutException;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para M-18:
 * - Propagación de excepciones en consultas core (no tragar errores devolviendo 0).
 * - Degradación controlada con parcial=true en módulos secundarios fallidos.
 * - Unificación y comportamiento de caché Caffeine (con evicción y limpieza).
 * - Pruebas directas de DashboardAssembler.
 */
@ExtendWith(MockitoExtension.class)
class ReportesServiceErrorAndCacheTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private FormularioCampoRepository formularioCampoRepository;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private DashboardQueryRepository queryRepository;

    private DashboardAssembler assembler;
    private CaffeineCacheManager cacheManager;
    private ReportesService reportesService;

    private final UUID eventoId = UUID.randomUUID();
    private final String tenantId = "tenant_test_m18";

    @BeforeEach
    void setUp() {
        assembler = new DashboardAssembler();

        cacheManager = new CaffeineCacheManager(
                CacheConfig.DASHBOARD_CACHE,
                CacheConfig.RESUMEN_CACHE);
        cacheManager.registerCustomCache(CacheConfig.DASHBOARD_CACHE, Caffeine.newBuilder()
                .maximumSize(500)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .build());
        cacheManager.registerCustomCache(CacheConfig.RESUMEN_CACHE, Caffeine.newBuilder()
                .maximumSize(500)
                .expireAfterWrite(60, TimeUnit.SECONDS)
                .build());

        reportesService = new ReportesService(
                eventoRepository,
                formularioCampoRepository,
                tenantRunner,
                queryRepository,
                assembler,
                cacheManager);

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(tenantId);
        evento.setActivo(true);
        evento.setRequiereHoteles(true);
        evento.setRequiereGrupos(false);
        evento.setRequierePagos(false);
        evento.setRequiereViajes(false);

        lenient().when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        lenient().when(tenantRunner.runInTenantContext(eq(tenantId), any(Supplier.class)))
                .thenAnswer(invocation -> {
                    Supplier<?> s = invocation.getArgument(1);
                    return s.get();
                });
    }

    @Test
    @DisplayName("M-18: Si la consulta de resumen falla por DataAccessException, la excepción se propaga y no se oculta como 0")
    void testCoreQueryFailurePropagatesResumenException() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenThrow(new QueryTimeoutException("Timeout de base de datos en consulta de resumen"));

        QueryTimeoutException ex = assertThrows(
                QueryTimeoutException.class,
                () -> reportesService.obtenerResumen(eventoId),
                "La falla en la consulta de resumen principal debe propagarse sin ser tragada como 0");

        assertTrue(ex.getMessage().contains("Timeout de base de datos"));
    }

    @Test
    @DisplayName("M-18: Si la consulta de registros por día falla en el dashboard, la excepción se propaga")
    void testCoreQueryFailurePropagatesRegistrosPorDiaException() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenReturn(new Object[] { 50L, 10L, 0L, 500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L });
        when(queryRepository.consultarRegistrosPorDiaRaw())
                .thenThrow(new DataRetrievalFailureException("Columna fecha_registro no accesible"));

        assertThrows(
                DataRetrievalFailureException.class,
                () -> reportesService.obtenerDashboard(eventoId),
                "La falla de registros por día debe propagarse en lugar de devolver lista vacía silenciosa");
    }

    @Test
    @DisplayName("M-18: Si un módulo secundario opcional (Hoteles) falla, se degrada a parcial=true y no se cachea")
    void testOptionalModuleFailureSetsParcialTrue() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenReturn(new Object[] { 100L, 20L, 5L, 2500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L });
        when(queryRepository.consultarRegistrosPorDiaRaw())
                .thenReturn(Collections.emptyList());
        when(formularioCampoRepository.findAllByOrderByOrdenAsc())
                .thenReturn(Collections.emptyList());
        when(queryRepository.consultarHotelesRaw())
                .thenThrow(new RuntimeException("Error temporal consultando hoteles"));

        DashboardResponse response = reportesService.obtenerDashboard(eventoId);

        assertNotNull(response);
        assertTrue(response.parcial(), "El dashboard degradado debe tener parcial=true");
        assertTrue(response.modulos().hoteles().isEmpty(), "Hoteles debe ser lista vacía al haber fallado el módulo");
        assertEquals(100, response.resumen().totalInscripciones(), "El resumen core se procesó correctamente");

        // Al ser parcial, NO se debió almacenar en la caché
        org.springframework.cache.Cache dCache = cacheManager.getCache(CacheConfig.DASHBOARD_CACHE);
        assertNotNull(dCache);
        assertNull(dCache.get(eventoId), "Respuestas parciales degradadas no deben cachearse");
    }

    @Test
    @DisplayName("M-18: Consulta exitosa de dashboard se almacena en la caché Caffeine y se invalida correctamente")
    void testSuccessfulDashboardIsCachedAndInvalidated() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenReturn(new Object[] { 100L, 20L, 5L, 2500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L });
        when(queryRepository.consultarRegistrosPorDiaRaw())
                .thenReturn(Collections.emptyList());
        when(formularioCampoRepository.findAllByOrderByOrdenAsc())
                .thenReturn(Collections.emptyList());
        when(queryRepository.consultarHotelesRaw())
                .thenReturn(Collections.emptyList());

        // Primera llamada: consulta BD
        DashboardResponse first = reportesService.obtenerDashboard(eventoId);
        assertNotNull(first);
        assertFalse(first.parcial());
        verify(queryRepository, times(1)).consultarResumenYEstadosRaw();

        // Segunda llamada: debe provenir de caché
        DashboardResponse second = reportesService.obtenerDashboard(eventoId);
        assertNotNull(second);
        assertSame(first, second, "La segunda llamada debe devolver la instancia en caché");
        verify(queryRepository, times(1)).consultarResumenYEstadosRaw(); // no vuelve a consultar

        // Invalidar caché
        reportesService.invalidarCacheEvento(eventoId);

        // Tercera llamada tras invalidación: debe volver a consultar BD
        DashboardResponse third = reportesService.obtenerDashboard(eventoId);
        assertNotNull(third);
        verify(queryRepository, times(2)).consultarResumenYEstadosRaw();
    }

    @Test
    @DisplayName("M-18: DashboardAssembler mapea correctamente métricas de resumen y estados contables")
    void testDashboardAssemblerResumenYEstados() {
        Object[] raw = new Object[] {
                150L,   // 0: total
                100L,   // 1: completados
                50L,    // 2: pendientes
                4500.50,// 3: ingresos
                80L,    // 4: gen_confirmado
                20L,    // 5: gen_completado
                45L,    // 6: gen_inscrito
                5L,     // 7: gen_cancelado
                10L,    // 8: pago_sintarifa
                20L,    // 9: pago_pendiente
                15L,    // 10: pago_parcial
                100L,   // 11: pago_completado
                5L,     // 12: pago_exonerado
                40L,    // 13: trans_asignado
                60L,    // 14: trans_pendiente
                10L,    // 15: trans_confirmado
                5L,     // 16: trans_cancelado
                35L,    // 17: trans_norequerido
                120L,   // 18: grupo_asignado
                30L,    // 19: grupo_singrupo
                90L,    // 20: hosp_asignado
                40L,    // 21: hosp_sinhab
                20L     // 22: hosp_norequerido
        };

        DashboardAssembler.ResumenYEstados resultado = assembler.ensamblarResumenYEstados(raw);
        assertNotNull(resultado);

        DashboardResumen res = resultado.resumen();
        assertEquals(150, res.totalInscripciones());
        assertEquals(100, res.completados());
        assertEquals(50, res.pendientes());
        assertEquals(4500.50, res.ingresos(), 0.001);

        DashboardEstados est = resultado.estados();
        assertEquals(80L, est.estadoGeneral().get("confirmado"));
        assertEquals(10L, est.estadoPago().get("sin_tarifa"));
        assertEquals(100L, est.estadoPago().get("completado"));
        assertEquals(40L, est.estadoTransporte().get("asignado"));
        assertEquals(120L, est.estadoGrupo().get("asignado"));
        assertEquals(90L, est.estadoHospedaje().get("asignado"));
    }

    @Test
    @DisplayName("M-18: DashboardAssembler procesa opciones de campos dinámicos y formatos de etiquetas")
    void testDashboardAssemblerGraficosDinamicos() {
        FormularioCampoEntity campo = new FormularioCampoEntity();
        campo.setId(UUID.randomUUID());
        campo.setLlave("talla_polo");
        campo.setEtiqueta("Talla de Polo");
        campo.setTipo(TipoCampoEnum.SELECT);

        Map<String, List<DataPointDTO>> cachedDataPoints = Map.of(
                "talla_polo", List.of(
                        new DataPointDTO("S", 10L),
                        new DataPointDTO("M", 25L),
                        new DataPointDTO("L", 15L)
                )
        );

        List<GraficoDinamicoDTO> graficos = assembler.ensamblarGraficosDinamicos(
                List.of(campo),
                cachedDataPoints,
                Map.of("talla_polo", 50L)
        );

        assertEquals(1, graficos.size());
        GraficoDinamicoDTO g = graficos.get(0);
        assertEquals("talla_polo", g.fieldKey());
        assertEquals("Talla de Polo", g.questionTitle());
        assertEquals("PIE", g.type());
        assertEquals(50L, g.totalAnswers());
        assertEquals(3, g.data().size());
    }
}
