package com.zendov.modulos.eventos.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormConfigRequestDTO;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.services.ReportesService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.flyway.enabled=false",
        "multitenancy.migrate-all-on-startup=false",
        "spring.datasource.hikari.connection-timeout=1500",
        "spring.datasource.hikari.initialization-fail-timeout=1",
        "aws_region=us-east-1",
        "aws_access_key_id=dummy",
        "aws_secret_access_key=dummy",
        "aws.ses.sender-email=test@example.com",
        "cloudflare.r2.bucket-name=dummy",
        "cloudflare.r2.account-id=dummy",
        "cloudflare.r2.access-key=dummy",
        "cloudflare.r2.secret-key=dummy",
        "cloudflare.r2.endpoint=https://dummy.r2.cloudflarestorage.com",
        "cloudflare.r2.public-url=https://dummy.r2.dev",
        "frontend.url.registro.viaje=https://dummy.com",
        "jwt.secret.key=MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDEyMzQ1Njc4",
        "cors.allowed-origins=http://localhost:5173",
        "registration-token.secret=mySecretKeyForTestingPurposesThatIsLongEnough1234567890"
})
class CrearEventoAtomicoPerformanceTest {

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private EventoService eventoService;

    @Autowired(required = false)
    private EventoRepository eventoRepository;

    @Autowired(required = false)
    private ReportesService reportesService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private UUID createdEventoId;
    private String createdTenantId;
    private static Boolean dbAvailable;

    @BeforeEach
    void checkDatabase() {
        Assumptions.assumeTrue(isDatabaseAvailable(),
                "PostgreSQL no accesible: omitiendo test de integración atómico de creación de eventos.");
    }

    @AfterEach
    void tearDown() {
        if (isDatabaseAvailable()) {
            if (createdEventoId != null && eventoRepository != null) {
                try {
                    eventoRepository.deleteById(createdEventoId);
                } catch (Exception ignored) {
                }
            }
            if (createdTenantId != null && jdbcTemplate != null) {
                try {
                    jdbcTemplate.execute("SET transaction_read_only = off; DROP SCHEMA IF EXISTS \"" + createdTenantId + "\" CASCADE;");
                } catch (Exception ignored) {
                }
            }
        }
        TenantContext.clear();
    }

    private boolean isDatabaseAvailable() {
        if (dbAvailable != null) {
            return dbAvailable;
        }
        if (jdbcTemplate == null || eventoService == null || reportesService == null) {
            dbAvailable = false;
            return false;
        }
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            dbAvailable = true;
        } catch (Exception e) {
            dbAvailable = false;
        }
        return dbAvailable;
    }

    @Test
    @DisplayName("Creación atómica de evento en 1 llamada aprovisiona esquema, inserta 8 campos, historial Flyway y precalienta caché")
    void testCrearEventoAtomicoConCamposConfiguracionYCachePrecalentada() {
        String testSlug = "slug-perf-" + System.currentTimeMillis();
        EventoRequestDTO request = new EventoRequestDTO();
        request.setNombre("Evento Test Atómico Performance");
        request.setSlug(testSlug);
        request.setFechaInicio(LocalDate.now());
        request.setFechaFin(LocalDate.now().plusDays(3));
        request.setRequierePagos(false);
        request.setRequiereViajes(false);
        request.setRequiereHoteles(false);
        request.setRequiereGrupos(false);

        // 1. Configuración visual
        ObjectNode visualConfig = objectMapper.createObjectNode();
        visualConfig.put("primaryColor", "#171615");
        visualConfig.put("title", "Registro VIP");
        request.setConfiguracion(new FormConfigRequestDTO(visualConfig));

        // 2. 8 Campos iniciales del formulario
        List<FormularioCampoBulkItemDTO> campos = new ArrayList<>();
        campos.add(new FormularioCampoBulkItemDTO("tmp_1", "nombre", "Nombres", TipoCampoEnum.TEXT, true, null, 1, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_2", "apellido", "Apellidos", TipoCampoEnum.TEXT, true, null, 2, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_3", "correo", "Correo Electrónico", TipoCampoEnum.EMAIL, true, null, 3, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_4", "documento", "DNI / Documento", TipoCampoEnum.TEXT, true, null, 4, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_5", "telefono", "Teléfono", TipoCampoEnum.TEL, false, null, 5, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_6", "institucion", "Institución / Empresa", TipoCampoEnum.TEXT, false, null, 6, false, null));
        
        ObjectNode opcionesCategoria = objectMapper.createObjectNode();
        opcionesCategoria.putArray("opciones").add("General").add("VIP").add("Estudiante");
        campos.add(new FormularioCampoBulkItemDTO("tmp_7", "categoria", "Categoría", TipoCampoEnum.SELECT, true, opcionesCategoria, 7, false, null));
        
        campos.add(new FormularioCampoBulkItemDTO("tmp_8", "comentarios", "Comentarios adicionales", TipoCampoEnum.PARAGRAPH, false, null, 8, false, null));
        request.setCamposIniciales(campos);

        // 3. Medir tiempo de creación atómica
        long inicioCreacion = System.currentTimeMillis();
        EventoResponseDTO response = eventoService.crearEvento(request);
        long duracionCreacionMs = System.currentTimeMillis() - inicioCreacion;

        assertNotNull(response, "El evento creado no debe ser null");
        assertNotNull(response.getId(), "El ID del evento no debe ser null");
        assertNotNull(response.getTenantId(), "El tenantId asignado no debe ser null");
        createdEventoId = response.getId();
        createdTenantId = response.getTenantId();

        // 4. Validar que el esquema tenant existe en Postgres
        Integer schemaExiste = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = ?",
                Integer.class,
                createdTenantId
        );
        assertEquals(1, schemaExiste, "El esquema del tenant debe existir en la base de datos");

        // 5. Validar que la tabla flyway_schema_history existe y tiene registros consolidados
        Integer flywayRecords = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".flyway_schema_history WHERE success = true", createdTenantId),
                Integer.class
        );
        assertNotNull(flywayRecords);
        assertTrue(flywayRecords > 0, "flyway_schema_history debe contener las versiones migradas");

        // 6. Validar que los 8 campos fueron guardados en campos_formulario
        Integer totalCampos = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".campos_formulario", createdTenantId),
                Integer.class
        );
        assertEquals(8, totalCampos, "Deben existir exactamente 8 campos en campos_formulario");

        // 7. Validar que tablas esenciales del tenant fueron creadas
        Integer tablasCount = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name IN ('participantes', 'grupos', 'campos_formulario')", createdTenantId),
                Integer.class,
                createdTenantId
        );
        assertEquals(3, tablasCount, "Las tablas participantes, grupos y campos_formulario deben existir en el tenant");

        // 8. Validar precalentamiento de caché de reportes / dashboard
        long inicioCache = System.nanoTime();
        DashboardResponse dashboard = reportesService.obtenerDashboard(createdEventoId);
        long duracionCacheMs = (System.nanoTime() - inicioCache) / 1_000_000;

        assertNotNull(dashboard, "El dashboard precalentado no debe ser null");
        assertNotNull(dashboard.resumen(), "El resumen del dashboard no debe ser null");
        assertEquals(0, dashboard.resumen().totalInscripciones(), "El total de inscripciones inicial debe ser 0");
        // El acceso a la caché debe ser inmediato (< 1000ms considerando latencia de red contra Supabase remoto)
        assertTrue(duracionCacheMs < 1000, "La lectura de dashboard en caché debe ser ultra-rápida (tomó " + duracionCacheMs + "ms)");
    }
}
