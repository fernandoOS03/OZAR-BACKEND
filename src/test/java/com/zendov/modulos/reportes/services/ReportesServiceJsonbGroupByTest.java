package com.zendov.modulos.reportes.services;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.reportes.dtos.CampoAnaliticaDTO;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.dtos.DataPointDTO;
import com.zendov.modulos.reportes.dtos.GraficoDinamicoDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test de Integración para BUG-02 y BUG-03 (JSONB GROUP BY y Prevención de 25P02).
 * Verifica que las consultas nativas en ReportesService:
 * 1. No lancen SQLState: 42803 ni 25P02 ni UnexpectedRollbackException.
 * 2. Manejen correctamente campos tipo array con valores escalares sin lanzar 22023.
 * 3. Excluyan registros donde deleted_at IS NOT NULL.
 */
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
        "jwt.secretString.key=mySecretKeyForTestingPurposesThatIsLongEnough1234567890",
        "cors.allowed-origins=*",
        "registration-token.secret=mySecretKeyForTestingPurposesThatIsLongEnough1234567890"
})
class ReportesServiceJsonbGroupByTest {

    private static final String TEST_TENANT = "evt_test_reportes_jsonb";

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    private TenantMigrationService tenantMigrationService;

    @Autowired(required = false)
    private ReportesService reportesService;

    @Autowired(required = false)
    private EventoRepository eventoRepository;

    private static Boolean dbAvailable;
    private UUID eventoId;

    @BeforeEach
    void setUp() {
        Assumptions.assumeTrue(isDatabaseAvailable(),
                "PostgreSQL no disponible o no accesible. Se omite el test de integración de ReportesService.");

        eventoId = UUID.randomUUID();

        dropTestSchema();
        tenantMigrationService.initDatabaseForTenant(TEST_TENANT);

        // Registrar evento en public.eventos
        EventoEntity evento = new EventoEntity();
        evento.setTenantId(TEST_TENANT);
        evento.setNombre("Evento Test JSONB GroupBy");
        evento.setSlug("evento-test-jsonb-" + UUID.randomUUID());
        evento.setFechaInicio(java.time.LocalDate.now());
        evento.setFechaFin(java.time.LocalDate.now().plusDays(5));
        evento.setActivo(true);
        evento.setRequierePagos(false);
        evento.setRequiereHoteles(false);
        evento.setRequiereGrupos(false);
        evento.setRequiereViajes(false);
        evento = eventoRepository.save(evento);
        eventoId = evento.getId();

        poblarDatosPrueba();
    }

    @AfterEach
    void tearDown() {
        if (isDatabaseAvailable()) {
            if (eventoId != null && eventoRepository != null) {
                try {
                    eventoRepository.deleteById(eventoId);
                } catch (Exception ignored) {
                }
            }
            dropTestSchema();
        }
        TenantContext.clear();
    }

    private boolean isDatabaseAvailable() {
        if (dbAvailable != null) {
            return dbAvailable;
        }
        if (jdbcTemplate == null || tenantMigrationService == null || reportesService == null) {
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

    private void dropTestSchema() {
        try {
            jdbcTemplate.execute("SET transaction_read_only = off; DROP SCHEMA IF EXISTS \"" + TEST_TENANT + "\" CASCADE;");
        } catch (Exception ignored) {
        }
    }

    private void poblarDatosPrueba() {
        // 1. Insertar campos de formulario cuantificables
        String insertCampoSql = String.format("""
                INSERT INTO "%s".campos_formulario (id, llave, etiqueta, tipo, orden, requerido, es_esencial)
                VALUES (?, ?, ?, ?, ?, false, false)
                """, TEST_TENANT);

        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "pais", "País de Origen", "SELECT", 1);
        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "hobbies", "Intereses", "CHECKBOX", 2);
        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "comentarios", "Comentarios Adicionales", "TEXT", 3);

        // 2. Insertar participantes con respuestas variadas
        String insertPartSql = String.format("""
                INSERT INTO "%s".participantes (id, respuestas_dinamicas, estado_general, fecha_registro, created_at, updated_at, deleted_at)
                VALUES (?, (?)::jsonb, 'CONFIRMADO', NOW(), NOW(), NOW(), ?)
                """, TEST_TENANT);

        // P1: Activo, país Perú, hobbies array [Fútbol, Música]
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\", \"Música\"], \"comentarios\": \"Excelente evento\"}", null);

        // P2: Activo, país Perú, hobbies array [Fútbol]
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\"]}", null);

        // P3: Activo, país Chile, hobbies array [Música, Lectura]
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Chile\", \"hobbies\": [\"Música\", \"Lectura\"]}", null);

        // P4: Activo, país Chile, hobbies ESCALAR ("NoEsArray") para verificar protección contra error 22023
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Chile\", \"hobbies\": \"NoEsArray\"}", null);

        // P5: Activo, respuestas vacías / nulas
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": null, \"hobbies\": null}", null);

        // P6: Soft-deleted (deleted_at != NULL), país Perú, hobbies [Fútbol] -> NO debe ser contabilizado
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\"]}", java.sql.Timestamp.valueOf("2026-01-01 10:00:00"));
    }

    @Test
    @DisplayName("BUG-02 y BUG-03: obtenerDashboard ejecuta agrupaciones JSONB nativas sin error 42803 ni 25P02, respetando deleted_at")
    void testObtenerDashboardSinErrorGroupByNiRollback() {
        assertDoesNotThrow(() -> {
            DashboardResponse dashboard = reportesService.obtenerDashboard(eventoId);
            assertNotNull(dashboard, "El dashboard retornado no debe ser null");
            assertNotNull(dashboard.resumen(), "El resumen no debe ser null");
            assertEquals(5, dashboard.resumen().totalInscripciones(), "El total de participantes activos debe ser 5 (excluyendo soft-deleted)");

            // Validar analítica del campo SELECT 'pais'
            GraficoDinamicoDTO graficoPais = dashboard.graficos().stream()
                    .filter(g -> "pais".equals(g.fieldKey()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(graficoPais, "Debe existir gráfico para el campo 'pais'");

            DataPointDTO peruPoint = graficoPais.data().stream()
                    .filter(dp -> "Perú".equalsIgnoreCase(dp.name()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(peruPoint, "Debe existir data point para 'Perú'");
            assertEquals(2L, peruPoint.value(), "Perú debe tener 2 votos (P1 y P2; P6 soft-deleted excluido)");

            DataPointDTO chilePoint = graficoPais.data().stream()
                    .filter(dp -> "Chile".equalsIgnoreCase(dp.name()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(chilePoint, "Debe existir data point para 'Chile'");
            assertEquals(2L, chilePoint.value(), "Chile debe tener 2 votos (P3 y P4)");

            // Validar analítica del campo CHECKBOX 'hobbies'
            GraficoDinamicoDTO graficoHobbies = dashboard.graficos().stream()
                    .filter(g -> "hobbies".equals(g.fieldKey()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(graficoHobbies, "Debe existir gráfico para el campo 'hobbies'");

            DataPointDTO futbolPoint = graficoHobbies.data().stream()
                    .filter(dp -> "Fútbol".equalsIgnoreCase(dp.name()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(futbolPoint, "Debe existir data point para 'Fútbol'");
            assertEquals(2L, futbolPoint.value(), "Fútbol debe tener 2 votos (P1 y P2; P6 soft-deleted excluido)");

            DataPointDTO musicaPoint = graficoHobbies.data().stream()
                    .filter(dp -> "Música".equalsIgnoreCase(dp.name()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(musicaPoint, "Debe existir data point para 'Música'");
            assertEquals(2L, musicaPoint.value(), "Música debe tener 2 votos (P1 y P3)");

            DataPointDTO lecturaPoint = graficoHobbies.data().stream()
                    .filter(dp -> "Lectura".equalsIgnoreCase(dp.name()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(lecturaPoint, "Debe existir data point para 'Lectura'");
            assertEquals(1L, lecturaPoint.value(), "Lectura debe tener 1 voto (P3)");
        });
    }
}
