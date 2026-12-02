package com.zendov.modulos.reportes.services;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.zendov.core.config.CacheConfig;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoRequestDTO;
import com.zendov.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.formularios.repositories.FormularioCampoRepository;
import com.zendov.modulos.formularios.repositories.PlantillaCampoRepository;
import com.zendov.modulos.formularios.services.FormularioCampoService;
import com.zendov.modulos.reportes.dtos.*;
import com.zendov.modulos.reportes.repositories.DashboardQueryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportesServiceTest {

    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private FormularioCampoRepository formularioCampoRepository;
    @Mock
    private PlantillaCampoRepository plantillaRepository;
    @Mock
    private TenantRunner tenantRunner;
    @Mock
    private TenantMigrationService tenantMigrationService;
    @Mock
    private DashboardQueryRepository queryRepository;
    @Mock
    private EntityManager entityManager;
    @Mock
    private Query mockQuery;

    private DashboardAssembler assembler;
    private CaffeineCacheManager cacheManager;
    private ReportesService reportesService;

    private final UUID eventoId = UUID.randomUUID();
    private final String tenantId = "evt_reportes_unit";

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(tenantId);
        assembler = new DashboardAssembler();

        cacheManager = new CaffeineCacheManager(CacheConfig.DASHBOARD_CACHE, CacheConfig.RESUMEN_CACHE);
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

        lenient().when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        lenient().when(tenantRunner.runInTenantContext(eq(tenantId), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Propagación de excepciones en consultas core (resumen y registros por día)")
    void coreFailuresPropagateExceptions() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenThrow(new QueryTimeoutException("Timeout en resumen"));
        assertThrows(QueryTimeoutException.class, () -> reportesService.obtenerResumen(eventoId));

        doReturn(new Object[] { 50L, 10L, 0L, 500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L })
                .when(queryRepository).consultarResumenYEstadosRaw();
        when(queryRepository.consultarRegistrosPorDiaRaw())
                .thenThrow(new DataRetrievalFailureException("Fallo en registros"));
        assertThrows(DataRetrievalFailureException.class, () -> reportesService.obtenerDashboard(eventoId));
    }

    @Test
    @DisplayName("Fallo de módulo secundario degrada a parcial=true y no cachea respuesta")
    void optionalModuleFailureSetsParcialTrueWithoutCaching() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenReturn(new Object[] { 100L, 20L, 5L, 2500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L });
        when(queryRepository.consultarRegistrosPorDiaRaw()).thenReturn(Collections.emptyList());
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(Collections.emptyList());
        when(queryRepository.consultarHotelesRaw()).thenThrow(new RuntimeException("Error hoteles"));

        DashboardResponse response = reportesService.obtenerDashboard(eventoId);

        assertTrue(response.parcial());
        assertTrue(response.modulos().hoteles().isEmpty());
        assertEquals(100, response.resumen().totalInscripciones());

        Cache dCache = cacheManager.getCache(CacheConfig.DASHBOARD_CACHE);
        assertNotNull(dCache);
        assertNull(dCache.get(eventoId));
    }

    @Test
    @DisplayName("Dashboard exitoso usa caché Caffeine y se invalida correctamente")
    void dashboardCacheHitAndEviction() {
        when(queryRepository.consultarResumenYEstadosRaw())
                .thenReturn(new Object[] { 100L, 20L, 5L, 2500.0, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L });
        when(queryRepository.consultarRegistrosPorDiaRaw()).thenReturn(Collections.emptyList());
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(Collections.emptyList());
        when(queryRepository.consultarHotelesRaw()).thenReturn(Collections.emptyList());

        DashboardResponse first = reportesService.obtenerDashboard(eventoId);
        DashboardResponse second = reportesService.obtenerDashboard(eventoId);
        assertSame(first, second);
        verify(queryRepository, times(1)).consultarResumenYEstadosRaw();

        reportesService.invalidarCacheEvento(eventoId);
        reportesService.obtenerDashboard(eventoId);
        verify(queryRepository, times(2)).consultarResumenYEstadosRaw();
    }

    @Test
    @DisplayName("DashboardAssembler mapea resumen, estados contables y gráficos dinámicos")
    void dashboardAssemblerMappings() {
        Object[] raw = new Object[] {
                150L, 100L, 50L, 4500.50,
                80L, 20L, 45L, 5L,
                10L, 20L, 15L, 100L, 5L,
                40L, 60L, 10L, 5L, 35L,
                120L, 30L, 90L, 40L, 20L
        };

        DashboardAssembler.ResumenYEstados resultado = assembler.ensamblarResumenYEstados(raw);
        assertEquals(150, resultado.resumen().totalInscripciones());
        assertEquals(new BigDecimal("4500.50"), resultado.resumen().ingresos());
        assertEquals(10L, resultado.estados().estadoPago().get("sin_tarifa"));
        assertEquals(100L, resultado.estados().estadoPago().get("completado"));

        FormularioCampoEntity campo = new FormularioCampoEntity();
        campo.setId(UUID.randomUUID());
        campo.setLlave("talla_polo");
        campo.setEtiqueta("Talla de Polo");
        campo.setTipo(TipoCampoEnum.SELECT);

        List<GraficoDinamicoDTO> graficos = assembler.ensamblarGraficosDinamicos(
                List.of(campo),
                Map.of("talla_polo", List.of(new DataPointDTO("S", 10L), new DataPointDTO("M", 25L))),
                Map.of("talla_polo", 35L));
        assertEquals(1, graficos.size());
        assertEquals("PIE", graficos.get(0).type());
        assertEquals(35L, graficos.get(0).totalAnswers());
    }

    @Test
    @DisplayName("Seguridad SQLi, caché LRU acotada a 200 entradas y consulta agregada única con jsonb_each_text")
    @SuppressWarnings("unchecked")
    void sqlInjectionProtectionLruCacheAndJsonbAggregation() {
        FormularioCampoService campoService = new FormularioCampoService(formularioCampoRepository, plantillaRepository);
        String llaveMaliciosa = "a' OR '1'='1";
        assertThrows(BadRequestException.class, () -> campoService.crearCampo(
                new FormularioCampoRequestDTO(null, llaveMaliciosa, "Mal", TipoCampoEnum.TEXT, false, null, 1, false, null)));

        ReportesService legacyEntityManagerService = new ReportesService(
                eventoRepository, formularioCampoRepository, tenantRunner, tenantMigrationService);
        ReflectionTestUtils.setField(legacyEntityManagerService, "entityManager", entityManager);

        FormularioCampoEntity campoMalicioso = new FormularioCampoEntity();
        campoMalicioso.setId(UUID.randomUUID());
        campoMalicioso.setLlave(llaveMaliciosa);
        campoMalicioso.setTipo(TipoCampoEnum.SELECT);
        campoMalicioso.setEtiqueta("Insegura");

        jakarta.persistence.Query emptyListQuery = mock(jakarta.persistence.Query.class);
        lenient().when(emptyListQuery.getSingleResult()).thenReturn(new Object[] { 0, 0, 0, 0.0 });
        lenient().when(emptyListQuery.getResultList()).thenReturn(Collections.emptyList());

        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campoMalicioso));
        when(mockQuery.getResultList()).thenReturn(Collections.singletonList(new Object[] { "talla_polo", "L", 10L }));
        when(entityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            String sql = inv.getArgument(0, String.class);
            if (sql != null && sql.contains("jsonb_each_text")) {
                return mockQuery;
            }
            return emptyListQuery;
        });

        legacyEntityManagerService.obtenerDashboard(eventoId);

        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeastOnce()).createNativeQuery(queryCaptor.capture());
        for (String sql : queryCaptor.getAllValues()) {
            assertFalse(sql.contains("a' OR '1'='1"));
        }
        long countJsonbQueries = queryCaptor.getAllValues().stream()
                .filter(sql -> sql.contains("jsonb_each_text") && sql.contains("CROSS JOIN LATERAL"))
                .count();
        assertEquals(1, countJsonbQueries);

        when(tenantRunner.runInTenantContext(anyString(), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        for (int i = 0; i < 250; i++) {
            UUID testEventId = UUID.randomUUID();
            EventoEntity ev = new EventoEntity();
            ev.setId(testEventId);
            ev.setTenantId("tenant_" + i);
            when(eventoRepository.findById(testEventId)).thenReturn(Optional.of(ev));
            legacyEntityManagerService.obtenerResumen(testEventId);
        }
        Map<UUID, ?> resumenCache = (Map<UUID, ?>) ReflectionTestUtils.getField(legacyEntityManagerService, "resumenCache");
        assertNotNull(resumenCache);
        assertEquals(200, resumenCache.size());
    }

    @Test
    @DisplayName("A-03: DashboardResumen y MetodoPagoDTO usan BigDecimal con escala 2 HALF_UP sin pérdida de precisión")
    void bigDecimalPrecisionScale2HalfUp() {
        DashboardAssembler.ResumenYEstados vacio = assembler.ensamblarResumenYEstados(null);
        assertEquals(new BigDecimal("0.00"), vacio.resumen().ingresos());

        Object[] row = new Object[] { 10L, 5L, 5L, new BigDecimal("1234.565") };
        DashboardAssembler.ResumenYEstados redondeado = assembler.ensamblarResumenYEstados(row);
        assertEquals(new BigDecimal("1234.57"), redondeado.resumen().ingresos());

        List<MetodoPagoDTO> pagos = assembler.ensamblarPagos(List.of(
                new Object[] { "PEN", 3L, new BigDecimal("999.994") },
                new Object[] { "USD", 1L, "150.105" },
                new Object[] { "EUR", 0L, null }
        ));
        assertEquals(3, pagos.size());
        assertEquals(new BigDecimal("999.99"), pagos.get(0).montoTotal());
        assertEquals(new BigDecimal("150.11"), pagos.get(1).montoTotal());
        assertEquals(new BigDecimal("0.00"), pagos.get(2).montoTotal());

        UUID sinTenantId = UUID.randomUUID();
        EventoEntity sinTenant = new EventoEntity();
        sinTenant.setId(sinTenantId);
        sinTenant.setTenantId("");
        when(eventoRepository.findById(sinTenantId)).thenReturn(Optional.of(sinTenant));
        DashboardResumen resumenVacio = reportesService.obtenerResumen(sinTenantId);
        assertEquals(new BigDecimal("0.00"), resumenVacio.ingresos());

        // Edge types en DashboardAssembler.toBigDecimal: Float, Double, NaN, Infinity, BigInteger, String, null
        assertEquals(new BigDecimal("10.01"), assembler.toBigDecimal(Float.valueOf(10.005f)));
        assertEquals(new BigDecimal("10.01"), assembler.toBigDecimal(Double.valueOf(10.005d)));
        assertEquals(new BigDecimal("0.00"), assembler.toBigDecimal(Double.NaN));
        assertEquals(new BigDecimal("0.00"), assembler.toBigDecimal(Double.POSITIVE_INFINITY));
        assertEquals(new BigDecimal("12345678901234567890.00"),
                assembler.toBigDecimal(new BigInteger("12345678901234567890")));
        assertEquals(new BigDecimal("10.01"), assembler.toBigDecimal("  10.005  "));
        assertEquals(new BigDecimal("0.00"), assembler.toBigDecimal("not-a-number"));
        assertEquals(new BigDecimal("0.00"), assembler.toBigDecimal(null));
    }
}
