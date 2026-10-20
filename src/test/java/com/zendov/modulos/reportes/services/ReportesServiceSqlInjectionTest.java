package com.zendov.modulos.reportes.services;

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
import com.zendov.modulos.reportes.dtos.DashboardResponse;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportesServiceSqlInjectionTest {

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
    private EntityManager entityManager;

    @Mock
    private Query mockQuery;

    private ReportesService reportesService;
    private FormularioCampoService formularioCampoService;

    private final UUID eventoId = UUID.randomUUID();
    private final String tenantId = "tenant_test";

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(tenantId);

        reportesService = new ReportesService(eventoRepository, formularioCampoRepository, tenantRunner, tenantMigrationService);
        ReflectionTestUtils.setField(reportesService, "entityManager", entityManager);

        formularioCampoService = new FormularioCampoService(formularioCampoRepository, plantillaRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("Debe rechazar la creación de un FormularioCampo con llave maliciosa que contenga payloads SQLi (INJ-01)")
    void testRechazarCreacionCampoConLlaveMaliciosa() {
        String llaveMaliciosa = "a' OR '1'='1";

        FormularioCampoRequestDTO dto = new FormularioCampoRequestDTO(
                null,
                llaveMaliciosa,
                "Campo Malicioso",
                TipoCampoEnum.TEXT,
                false,
                null,
                1,
                false,
                null
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                formularioCampoService.crearCampo(dto));

        assertTrue(ex.getMessage().contains("no es válida"), "Debe indicar que la llave es inválida");
        verify(formularioCampoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Debe tratar la llave como parámetro enlazado seguro y rechazar/neutralizar payloads SQLi en ReportesService")
    @SuppressWarnings("unchecked")
    void testNeutralizarSqlInjectionEnReportesService() {
        String llaveMaliciosa = "a' OR '1'='1";

        FormularioCampoEntity campoMalicioso = new FormularioCampoEntity();
        campoMalicioso.setId(UUID.randomUUID());
        campoMalicioso.setLlave(llaveMaliciosa);
        campoMalicioso.setTipo(TipoCampoEnum.SELECT);
        campoMalicioso.setEtiqueta("Etiqueta Insegura");

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(tenantId);
        evento.setActivo(true);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));

        // Configurar tenantRunner para invocar el supplier
        when(tenantRunner.runInTenantContext(eq(tenantId), any(Supplier.class))).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });

        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campoMalicioso));

        // Mock para las queries nativas de agregarResumen, agregarEstados, agregarRegistrosPorDia
        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new Object[] { 0, 0, 0, 0.0 });
        when(mockQuery.getResultList()).thenReturn(List.of());

        DashboardResponse response = reportesService.obtenerDashboard(eventoId);

        assertNotNull(response);

        // Verificar que en NINGÚN momento se construyó una consulta interpolando el payload en el SQL crudo
        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeastOnce()).createNativeQuery(queryCaptor.capture());

        for (String executedSql : queryCaptor.getAllValues()) {
            assertFalse(executedSql.contains("a' OR '1'='1"),
                    "El SQL nativo no debe contener nunca la llave interpolada textualmente: " + executedSql);
        }
    }

    @Test
    @DisplayName("PERF-18: Bounded LRU Cache debe limitar el tamaño máximo a 200 entradas evitando fugas de memoria")
    @SuppressWarnings("unchecked")
    void testLruCacheMax200Entries() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new Object[] { 0, 0, 0, 0.0 });
        when(tenantRunner.runInTenantContext(anyString(), any(Supplier.class))).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });

        // Simular 250 eventos distintos
        for (int i = 0; i < 250; i++) {
            UUID testEventId = UUID.randomUUID();
            EventoEntity ev = new EventoEntity();
            ev.setId(testEventId);
            ev.setTenantId("tenant_" + i);
            when(eventoRepository.findById(testEventId)).thenReturn(Optional.of(ev));

            reportesService.obtenerResumen(testEventId);
        }

        Map<UUID, ?> resumenCache = (Map<UUID, ?>) ReflectionTestUtils.getField(reportesService, "resumenCache");
        assertNotNull(resumenCache);
        assertEquals(200, resumenCache.size(), "El tamaño del cache LRU debe estar acotado a exactamente 200 entradas");
    }

    @Test
    @DisplayName("PERF-03: PrecalcularDataPoints debe usar una sola consulta agregada con jsonb_each_text")
    @SuppressWarnings("unchecked")
    void testPrecalcularDataPointsConsultaUnica() {
        FormularioCampoEntity campo1 = new FormularioCampoEntity();
        campo1.setId(UUID.randomUUID());
        campo1.setLlave("talla_polo");
        campo1.setTipo(TipoCampoEnum.SELECT);

        FormularioCampoEntity campo2 = new FormularioCampoEntity();
        campo2.setId(UUID.randomUUID());
        campo2.setLlave("tipo_alimentacion");
        campo2.setTipo(TipoCampoEnum.RADIO);

        FormularioCampoEntity campo3 = new FormularioCampoEntity();
        campo3.setId(UUID.randomUUID());
        campo3.setLlave("intereses");
        campo3.setTipo(TipoCampoEnum.CHECKBOX);

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(tenantId);
        evento.setActivo(true);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenantContext(eq(tenantId), any(Supplier.class))).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });
        when(formularioCampoRepository.findAllByOrderByOrdenAsc()).thenReturn(List.of(campo1, campo2, campo3));

        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(new Object[] { 0, 0, 0, 0.0 });
        when(mockQuery.getResultList()).thenReturn(List.of(
                new Object[] { "talla_polo", "L", 10L },
                new Object[] { "tipo_alimentacion", "VEGANO", 5L },
                new Object[] { "intereses", "[\"Tech\", \"Design\"]", 8L }
        ));

        DashboardResponse response = reportesService.obtenerDashboard(eventoId);

        assertNotNull(response);

        // Verificar que la consulta JSONB agregada se llamó
        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager, atLeastOnce()).createNativeQuery(queryCaptor.capture());

        long countJsonbQueries = queryCaptor.getAllValues().stream()
                .filter(sql -> sql.contains("jsonb_each_text") && sql.contains("CROSS JOIN LATERAL"))
                .count();

        assertEquals(1, countJsonbQueries, "Debe ejecutarse exactamente UNA consulta agregada con jsonb_each_text para todos los campos");
    }
}
