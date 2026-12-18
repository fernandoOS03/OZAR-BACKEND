package com.zendov.core.multitenancy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.dtos.FormConfigRequestDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.eventos.services.EventoService;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.pagos.services.CanalPagoService;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MultiTenantPostgresIntegrationTest extends AbstractPostgresIntegrationTest {

    private String testTenant;
    private UUID createdEventoId;
    private String createdPerfTenant;

    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantMigrationService tenantMigrationService;
    @Autowired
    private SchemaMultiTenantConnectionProvider connectionProvider;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private EventoRepository eventoRepository;
    @Autowired
    private EventoService eventoService;
    @Autowired
    private CanalPagoService canalPagoService;
    @Autowired
    private ReportesService reportesService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        testTenant = "evt_it_" + UUID.randomUUID().toString().replace("-", "");
        tenantMigrationService.initDatabaseForTenant(testTenant);
    }

    @AfterEach
    void tearDown() {
        if (createdEventoId != null) {
            try {
                eventoRepository.deleteById(createdEventoId);
            } catch (Exception ignored) {
            }
            createdEventoId = null;
        }
        dropSchemaIfValid(testTenant);
        dropSchemaIfValid(createdPerfTenant);
        createdPerfTenant = null;
        TenantContext.clear();
    }

    private void dropSchemaIfValid(String schema) {
        if (schema != null && schema.matches("evt_[a-z0-9_]+")) {
            try {
                jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + schema + "\" CASCADE");
            } catch (Exception ignored) {
            }
        }
    }

    @Test
    @DisplayName("releaseConnection restablece search_path TO public sin contaminar el pool")
    void testSearchPathResetPersistsAfterReleaseConnection() throws Exception {
        Connection tenantConn = connectionProvider.getConnection(testTenant);
        try (Statement st = tenantConn.createStatement();
             ResultSet rs = st.executeQuery("SHOW search_path")) {
            assertTrue(rs.next());
            assertTrue(rs.getString(1).contains(testTenant));
        } finally {
            connectionProvider.releaseConnection(testTenant, tenantConn);
        }

        try (Connection nextConn = dataSource.getConnection();
             Statement st = nextConn.createStatement();
             ResultSet rs = st.executeQuery("SHOW search_path")) {
            assertTrue(rs.next());
            String searchPath = rs.getString(1);
            assertFalse(searchPath.contains(testTenant));
            assertTrue(searchPath.contains("public"));
        }
    }

    @Test
    @DisplayName("canal_pago nace vacío, se siembra bajo demanda e índice único bloquea duplicados activos")
    void testCanalPagoVacioYIndiceUnicoTransaccion() {
        Integer canalesAntes = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".canal_pago", testTenant), Integer.class);
        assertEquals(0, canalesAntes);

        canalPagoService.sembrarCanalesInicialesEnEsquema(testTenant);

        UUID canalId = jdbcTemplate.queryForObject(
                String.format("SELECT id FROM \"%s\".canal_pago WHERE tipo = 'TRANSFERENCIA_BANCARIA' LIMIT 1", testTenant),
                UUID.class);
        assertNotNull(canalId);

        UUID partId = UUID.randomUUID();
        UUID cuentaId = UUID.randomUUID();
        jdbcTemplate.update(
                String.format("INSERT INTO \"%s\".participantes (id, respuestas_dinamicas, created_at, updated_at) VALUES (?, '{}'::jsonb, NOW(), NOW())", testTenant),
                partId);
        jdbcTemplate.update(
                String.format("INSERT INTO \"%s\".cuenta_pago (id, total_abonado, estado_pago, version, participante_id, created_at) VALUES (?, 125.00, 'PARCIAL', 0, ?, NOW())", testTenant),
                cuentaId, partId);

        String insertTxSql = String.format("""
                INSERT INTO "%s".transacciones (id, fecha_registro, monto, codigo_moneda, tipo, estado, numero_operacion, canal_pago_id, cuenta_pago_id)
                VALUES (?, NOW(), 50.00, 'PEN', 'ABONO', 'ACTIVA', ?, ?, ?)
                """, testTenant);
        jdbcTemplate.update(insertTxSql, UUID.randomUUID(), "OP-HIST-001", canalId, cuentaId);

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(insertTxSql, UUID.randomUUID(), "op-hist-001", canalId, cuentaId));
    }

    @Test
    @DisplayName("V1 tenant soporta codigo_viaje de 10 caracteres, sin tabla staff local y FK a public.staff")
    void testEsquemaLimpioStaffYCodigoViaje() {
        UUID pId = UUID.randomUUID();
        jdbcTemplate.update(
                String.format("INSERT INTO \"%s\".participantes (id, respuestas_dinamicas, codigo_viaje, created_at, updated_at) VALUES (?, '{}'::jsonb, ?, NOW(), NOW())", testTenant),
                pId, "VALID12345");
        String code = jdbcTemplate.queryForObject(
                String.format("SELECT codigo_viaje FROM \"%s\".participantes WHERE id = ?", testTenant),
                String.class, pId);
        assertEquals("VALID12345", code);

        Integer tenantStaffExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = 'staff'",
                Integer.class, testTenant);
        assertEquals(0, tenantStaffExists);

        String fkStaffDef = jdbcTemplate.queryForObject(
                """
                SELECT pg_get_constraintdef(con.oid)
                FROM pg_constraint con
                JOIN pg_class rel ON rel.oid = con.conrelid
                JOIN pg_namespace n ON n.oid = rel.relnamespace
                WHERE n.nspname = ? AND rel.relname = 'escaneos' AND con.conname = 'escaneos_staff_id_fkey'
                """,
                String.class, testTenant);
        assertNotNull(fkStaffDef);
        assertTrue(fkStaffDef.contains("REFERENCES staff(id)") || fkStaffDef.contains("REFERENCES public.staff(id)"));
    }

    @Test
    @DisplayName("editarEvento cambiando módulos recalcula estados y siembra canales al activar pagos")
    void testEditarEventoCambiandoModulosContraPostgresReal() {
        EventoEntity evento = new EventoEntity();
        evento.setNombre("Evento IT N-01");
        evento.setSlug("evento-it-" + UUID.randomUUID().toString().substring(0, 8));
        evento.setTenantId(testTenant);
        evento.setActivo(true);
        evento.setConfiguration(EventConfiguration.builder().evento(evento).build());
        evento = eventoRepository.saveAndFlush(evento);
        createdEventoId = evento.getId();

        UUID partId = UUID.randomUUID();
        jdbcTemplate.update(
                String.format("""
                        INSERT INTO "%s".participantes
                            (id, respuestas_dinamicas, estado_pago, estado_transporte, estado_grupo, estado_hospedaje, estado_general, created_at, updated_at)
                        VALUES (?, '{}'::jsonb, 'NO_APLICA', 'NO_APLICA', 'NO_APLICA', 'NO_APLICA', 'INSCRITO', NOW(), NOW())
                        """, testTenant),
                partId);

        EventoRequestDTO editDto = new EventoRequestDTO();
        editDto.setNombre("Evento IT N-01 Editado");
        editDto.setSlug(evento.getSlug());
        editDto.setRequierePagos(true);

        EventoResponseDTO updated = assertDoesNotThrow(() -> eventoService.editarEvento(createdEventoId, editDto));
        assertTrue(updated.isRequierePagos());

        String estadoPagoActual = jdbcTemplate.queryForObject(
                String.format("SELECT estado_pago FROM \"%s\".participantes WHERE id = ?", testTenant),
                String.class, partId);
        assertEquals("PENDIENTE", estadoPagoActual);

        Integer canalesSembrados = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".canal_pago", testTenant), Integer.class);
        assertNotNull(canalesSembrados);
        assertTrue(canalesSembrados > 0);
    }

    @Test
    @DisplayName("Soft-Delete vs Unique Index: permite re-inscripción tras borrado lógico y bloquea duplicados activos")
    void testSoftDeleteVsUniqueIndexParticipantes() {
        String insertSql = String.format("""
                INSERT INTO "%s".participantes (id, respuestas_dinamicas, fecha_registro, created_at, updated_at)
                VALUES (?, (?)::jsonb, NOW(), NOW(), NOW())
                """, testTenant);

        UUID partId1 = UUID.randomUUID();
        jdbcTemplate.update(insertSql, partId1, "{\"nroDocumento\": \"12345678\"}");
        jdbcTemplate.update(String.format("UPDATE \"%s\".participantes SET deleted_at = NOW() WHERE id = ?", testTenant), partId1);

        jdbcTemplate.update(insertSql, UUID.randomUUID(), "{\"nroDocumento\": \"12345678\"}");
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(insertSql, UUID.randomUUID(), "{\"nroDocumento\": \"12345678\"}"));
    }

    @Test
    @DisplayName("FK Circular diferida: permite insertar grupo antes del participante maestro en la misma transacción")
    void testFkCircularGruposMaestroDeferrable() {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        UUID maestroId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();

        txTemplate.execute(status -> {
            jdbcTemplate.update(
                    String.format("INSERT INTO \"%s\".grupos (id, nombre, genero, edad_minima, edad_maxima, capacidad_max, maestro_id, created_at, updated_at) VALUES (?, 'Grupo Pruebas', 'MIXTO', 18, 50, 10, ?, NOW(), NOW())", testTenant),
                    grupoId, maestroId);
            jdbcTemplate.update(
                    String.format("INSERT INTO \"%s\".participantes (id, grupo_id, respuestas_dinamicas, fecha_registro, created_at, updated_at) VALUES (?, ?, (?)::jsonb, NOW(), NOW(), NOW())", testTenant),
                    maestroId, grupoId, "{\"nroDocumento\": \"87654321\"}");
            return true;
        });

        assertEquals(1, jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".grupos WHERE id = ?", testTenant), Integer.class, grupoId));
    }

    @Test
    @DisplayName("Índice GIN idx_part_respuestas_gin usa jsonb_path_ops")
    void testIndiceGinJsonbPathOps() {
        String opClass = jdbcTemplate.queryForObject(
                """
                SELECT opc.opcname
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN pg_opclass opc ON opc.oid = i.indclass[0]
                WHERE n.nspname = ? AND c.relname = 'idx_part_respuestas_gin'
                """,
                String.class, testTenant);
        assertEquals("jsonb_path_ops", opClass);
    }

    @Test
    @DisplayName("Creación atómica de evento provisiona esquema V1, 8 campos batch, 0 canales si pagos=false y precalienta caché")
    void testCrearEventoAtomicoConCamposConfiguracionYCachePrecalentada() {
        EventoRequestDTO request = new EventoRequestDTO();
        request.setNombre("Evento Test Atómico Performance");
        request.setSlug("slug-perf-" + System.currentTimeMillis());

        ObjectNode visualConfig = objectMapper.createObjectNode();
        visualConfig.put("primaryColor", "#171615");
        visualConfig.put("title", "Registro VIP");
        request.setConfiguracion(new FormConfigRequestDTO(visualConfig));

        List<FormularioCampoBulkItemDTO> campos = new ArrayList<>();
        campos.add(new FormularioCampoBulkItemDTO("tmp_1", "nombre", "Nombres", TipoCampoEnum.TEXT, true, null, 1, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_2", "apellido", "Apellidos", TipoCampoEnum.TEXT, true, null, 2, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_3", "correo", "Correo Electrónico", TipoCampoEnum.EMAIL, true, null, 3, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_4", "documento", "DNI / Documento", TipoCampoEnum.TEXT, true, null, 4, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_5", "telefono", "Teléfono", TipoCampoEnum.TEL, false, null, 5, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_6", "institucion", "Institución", TipoCampoEnum.TEXT, false, null, 6, false, null));
        ObjectNode opcionesCategoria = objectMapper.createObjectNode();
        opcionesCategoria.putArray("opciones").add("General").add("VIP");
        campos.add(new FormularioCampoBulkItemDTO("tmp_7", "categoria", "Categoría", TipoCampoEnum.SELECT, true, opcionesCategoria, 7, false, null));
        campos.add(new FormularioCampoBulkItemDTO("tmp_8", "comentarios", "Comentarios", TipoCampoEnum.PARAGRAPH, false, null, 8, false, null));
        request.setCamposIniciales(campos);

        EventoResponseDTO response = eventoService.crearEvento(request);
        createdEventoId = response.getId();
        createdPerfTenant = response.getTenantId();

        assertEquals(1, jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".flyway_schema_history WHERE version = '1' AND success = true", createdPerfTenant),
                Integer.class));
        assertEquals(8, jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".campos_formulario", createdPerfTenant), Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".canal_pago", createdPerfTenant), Integer.class));

        DashboardResponse dashboard = reportesService.obtenerDashboard(createdEventoId);
        assertNotNull(dashboard);
        assertEquals(0, dashboard.resumen().totalInscripciones());
    }
}
