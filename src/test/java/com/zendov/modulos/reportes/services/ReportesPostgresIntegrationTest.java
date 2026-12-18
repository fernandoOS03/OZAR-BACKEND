package com.zendov.modulos.reportes.services;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.dtos.DataPointDTO;
import com.zendov.modulos.reportes.dtos.GraficoDinamicoDTO;
import com.zendov.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReportesPostgresIntegrationTest extends AbstractPostgresIntegrationTest {

    private String testTenant;
    private UUID eventoId;

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantMigrationService tenantMigrationService;
    @Autowired
    private ReportesService reportesService;
    @Autowired
    private EventoRepository eventoRepository;

    @BeforeEach
    void setUp() {
        testTenant = "evt_rep_" + UUID.randomUUID().toString().replace("-", "");
        tenantMigrationService.initDatabaseForTenant(testTenant);

        EventoEntity evento = new EventoEntity();
        evento.setTenantId(testTenant);
        evento.setNombre("Evento Test JSONB GroupBy");
        evento.setSlug("evento-test-jsonb-" + UUID.randomUUID());
        evento.setActivo(true);
        evento.setConfiguration(EventConfiguration.builder().evento(evento).build());
        evento = eventoRepository.save(evento);
        eventoId = evento.getId();

        poblarDatosPrueba();
    }

    @AfterEach
    void tearDown() {
        if (eventoId != null) {
            try {
                eventoRepository.deleteById(eventoId);
            } catch (Exception ignored) {
            }
        }
        if (testTenant != null && testTenant.matches("evt_rep_[a-f0-9]{32}")) {
            try {
                jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + testTenant + "\" CASCADE");
            } catch (Exception ignored) {
            }
        }
        TenantContext.clear();
    }

    private void poblarDatosPrueba() {
        String insertCampoSql = String.format("""
                INSERT INTO "%s".campos_formulario (id, llave, etiqueta, tipo, orden, requerido, es_esencial)
                VALUES (?, ?, ?, ?, ?, false, false)
                """, testTenant);

        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "pais", "País de Origen", "SELECT", 1);
        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "hobbies", "Intereses", "CHECKBOX", 2);
        jdbcTemplate.update(insertCampoSql, UUID.randomUUID(), "comentarios", "Comentarios", "TEXT", 3);

        String insertPartSql = String.format("""
                INSERT INTO "%s".participantes (id, respuestas_dinamicas, estado_general, fecha_registro, created_at, updated_at, deleted_at)
                VALUES (?, (?)::jsonb, 'CONFIRMADO', NOW(), NOW(), NOW(), ?)
                """, testTenant);

        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\", \"Música\"], \"comentarios\": \"Excelente\"}", null);
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\"]}", null);
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Chile\", \"hobbies\": [\"Música\", \"Lectura\"]}", null);
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Chile\", \"hobbies\": \"NoEsArray\"}", null);
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": null, \"hobbies\": null}", null);
        jdbcTemplate.update(insertPartSql, UUID.randomUUID(),
                "{\"pais\": \"Perú\", \"hobbies\": [\"Fútbol\"]}", Timestamp.valueOf("2026-01-01 10:00:00"));
    }

    @Test
    @DisplayName("obtenerDashboard ejecuta agrupaciones JSONB nativas respetando deleted_at y escalares en arrays")
    void testObtenerDashboardSinErrorGroupByNiRollback() {
        DashboardResponse dashboard = reportesService.obtenerDashboard(eventoId);
        assertNotNull(dashboard);
        assertEquals(5, dashboard.resumen().totalInscripciones());

        GraficoDinamicoDTO graficoPais = dashboard.graficos().stream()
                .filter(g -> "pais".equals(g.fieldKey()))
                .findFirst()
                .orElseThrow();

        DataPointDTO peruPoint = graficoPais.data().stream()
                .filter(dp -> "Perú".equalsIgnoreCase(dp.name()))
                .findFirst()
                .orElseThrow();
        assertEquals(2L, peruPoint.value());

        DataPointDTO chilePoint = graficoPais.data().stream()
                .filter(dp -> "Chile".equalsIgnoreCase(dp.name()))
                .findFirst()
                .orElseThrow();
        assertEquals(2L, chilePoint.value());

        GraficoDinamicoDTO graficoHobbies = dashboard.graficos().stream()
                .filter(g -> "hobbies".equals(g.fieldKey()))
                .findFirst()
                .orElseThrow();

        assertEquals(2L, graficoHobbies.data().stream()
                .filter(dp -> "Fútbol".equalsIgnoreCase(dp.name())).findFirst().orElseThrow().value());
        assertEquals(2L, graficoHobbies.data().stream()
                .filter(dp -> "Música".equalsIgnoreCase(dp.name())).findFirst().orElseThrow().value());
        assertEquals(1L, graficoHobbies.data().stream()
                .filter(dp -> "Lectura".equalsIgnoreCase(dp.name())).findFirst().orElseThrow().value());
    }
}
