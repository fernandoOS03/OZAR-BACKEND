package com.zendov.modulos.reportes.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.enums.EstadoEvento;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.reportes.dtos.CatalogoReportesResponseDTO;
import com.zendov.modulos.reportes.dtos.ColumnaReporteDTO;
import com.zendov.modulos.reportes.dtos.FiltroReporteRequest;
import com.zendov.modulos.reportes.dtos.ReporteExportResult;
import com.zendov.modulos.reportes.dtos.VistaPreviaReporteResponseDTO;
import com.zendov.modulos.reportes.enums.FormatoReporteEnum;
import com.zendov.modulos.reportes.enums.TipoReporteEnum;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.support.AbstractPostgresIntegrationTest;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ReporteExportPostgresIntegrationTest extends AbstractPostgresIntegrationTest {

    private String tenantPrincipal;
    private String tenantViajes;
    private String tenantInactivo;
    private UUID eventoId;
    private UUID eventoViajesId;
    private UUID eventoInactivoId;
    private UUID staffId;

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantMigrationService tenantMigrationService;
    @Autowired
    private EventoRepository eventoRepository;
    @Autowired
    private ReporteExportService reporteExportService;

    @BeforeEach
    void setUp() {
        tenantPrincipal = "evt_repexp_" + UUID.randomUUID().toString().replace("-", "");
        tenantViajes = "evt_repvia_" + UUID.randomUUID().toString().replace("-", "");
        tenantInactivo = "evt_repina_" + UUID.randomUUID().toString().replace("-", "");

        tenantMigrationService.initDatabaseForTenant(tenantPrincipal);
        tenantMigrationService.initDatabaseForTenant(tenantViajes);
        tenantMigrationService.initDatabaseForTenant(tenantInactivo);

        EventoEntity evento = new EventoEntity();
        evento.setTenantId(tenantPrincipal);
        evento.setNombre("Campamento Dinámico 2026");
        evento.setSlug("campamento-dinamico-" + UUID.randomUUID());
        evento.setActivo(true);
        evento.setEstadoEvento(EstadoEvento.ACTIVO);
        evento.setConfiguration(EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .gruposActivo(true)
                .hotelesActivo(true)
                .checkinActivo(true)
                .viajesActivo(false)
                .build());
        evento = eventoRepository.save(evento);
        eventoId = evento.getId();

        EventoEntity eventoViajes = new EventoEntity();
        eventoViajes.setTenantId(tenantViajes);
        eventoViajes.setNombre("Evento Con Viajes");
        eventoViajes.setSlug("evento-viajes-" + UUID.randomUUID());
        eventoViajes.setActivo(true);
        eventoViajes.setEstadoEvento(EstadoEvento.FINALIZADO);
        eventoViajes.setConfiguration(EventConfiguration.builder()
                .evento(eventoViajes)
                .viajesActivo(true)
                .build());
        eventoViajes = eventoRepository.save(eventoViajes);
        eventoViajesId = eventoViajes.getId();

        EventoEntity eventoInactivo = new EventoEntity();
        eventoInactivo.setTenantId(tenantInactivo);
        eventoInactivo.setNombre("Evento Deshabilitado");
        eventoInactivo.setSlug("evento-inactivo-" + UUID.randomUUID());
        eventoInactivo.setActivo(false);
        eventoInactivo.setConfiguration(EventConfiguration.builder()
                .evento(eventoInactivo)
                .pagosActivo(true)
                .build());
        eventoInactivo = eventoRepository.save(eventoInactivo);
        eventoInactivoId = eventoInactivo.getId();

        poblarDatosEventoPrincipal();
        poblarDatosEventoViajes();
    }

    @AfterEach
    void tearDown() {
        for (UUID id : List.of(eventoId, eventoViajesId, eventoInactivoId)) {
            if (id != null) {
                try {
                    eventoRepository.deleteById(id);
                } catch (Exception ignored) {
                }
            }
        }
        for (String schema : List.of(tenantPrincipal, tenantViajes, tenantInactivo)) {
            if (schema != null && schema.matches("evt_[a-z0-9_]+")) {
                try {
                    jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + schema + "\" CASCADE");
                } catch (Exception ignored) {
                }
            }
        }
        TenantContext.clear();
    }

    private void poblarDatosEventoPrincipal() {
        String insertCampo = String.format("""
                INSERT INTO "%s".campos_formulario (id, llave, etiqueta, tipo, orden, requerido, es_esencial, reglas_validacion)
                VALUES (?, ?, ?, ?, ?, false, false, ?::jsonb)
                """, tenantPrincipal);

        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "documento", "Documento", "DOCUMENTO", 1, "{\"dataSource\":\"DOCUMENTO\"}");
        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "nombres", "Nombres", "TEXT", 2, null);
        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "apellidos", "Apellidos", "TEXT", 3, null);
        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "pais", "País", "SELECT", 4, "{\"dataSource\":\"COUNTRIES\"}");
        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "talla_polo", "Talla de Polo", "SELECT", 5, null);
        jdbcTemplate.update(insertCampo, UUID.randomUUID(), "hobbies", "Intereses", "CHECKBOX", 6, null);

        UUID grupoId = UUID.randomUUID();
        UUID participanteConTodoId = UUID.randomUUID();
        UUID participanteSinAsignarId = UUID.randomUUID();
        UUID participanteEliminadoId = UUID.randomUUID();

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".grupos (id, nombre, genero, edad_minima, edad_maxima, capacidad_max)
                VALUES (?, 'Grupo Alfa', 'MIXTO', 15, 30, 20)
                """, tenantPrincipal), grupoId);

        UUID hotelId = UUID.randomUUID();
        UUID habitacionId = UUID.randomUUID();
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".hoteles (id, nombre, direccion) VALUES (?, 'Hotel Sol', 'Av. Central 123')
                """, tenantPrincipal), hotelId);
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".habitaciones (id, hotel_id, numero, tipo, capacidad_max) VALUES (?, ?, '204', 'Doble', 2)
                """, tenantPrincipal), habitacionId, hotelId);

        String insertPart = String.format("""
                INSERT INTO "%s".participantes
                (id, respuestas_dinamicas, estado_general, estado_pago, estado_grupo, estado_hospedaje, categoria_tarifa, fecha_registro, grupo_id, habitacion_id, deleted_at)
                VALUES (?, ?::jsonb, ?, ?, ?, ?, ?, NOW(), ?, ?, ?)
                """, tenantPrincipal);

        jdbcTemplate.update(insertPart,
                participanteConTodoId,
                "{\"tipoDocumento\":\"DNI\",\"nroDocumento\":\"71112223\",\"nombres\":\"Ana\",\"apellidos\":\"Quispe\",\"pais\":\"PE\",\"talla_polo\":\"XL\",\"hobbies\":[\"Música\",\"Teatro\"]}",
                "CONFIRMADO", "PENDIENTE", "ASIGNADO", "ASIGNADO", "General",
                grupoId, habitacionId, null);

        jdbcTemplate.update(insertPart,
                participanteSinAsignarId,
                "{\"tipoDocumento\":\"CE\",\"nroDocumento\":\"90011223\",\"nombres\":\"Carlos\",\"apellidos\":\"Mendoza\",\"pais\":\"CL\",\"talla_polo\":\"M\",\"hobbies\":[\"Deporte\"]}",
                "INSCRITO", "PENDIENTE", "PENDIENTE", "PENDIENTE", null,
                null, null, null);

        jdbcTemplate.update(insertPart,
                participanteEliminadoId,
                "{\"tipoDocumento\":\"DNI\",\"nroDocumento\":\"00000000\",\"nombres\":\"Eliminado\",\"apellidos\":\"Test\"}",
                "INSCRITO", "PENDIENTE", "PENDIENTE", "PENDIENTE", null,
                null, null, Timestamp.valueOf("2026-01-01 00:00:00"));

        jdbcTemplate.update(String.format("""
                UPDATE "%s".grupos SET maestro_id = ? WHERE id = ?
                """, tenantPrincipal), participanteConTodoId, grupoId);

        UUID cuentaId = UUID.randomUUID();
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".cuenta_pago (id, participante_id, tarifa_estimada, tarifa_congelada, total_abonado, codigo_moneda, estado_pago)
                VALUES (?, ?, 200.00, 200.00, 50.00, 'PEN', 'PARCIAL')
                """, tenantPrincipal), cuentaId, participanteConTodoId);

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".cuenta_pago (id, participante_id, tarifa_estimada, tarifa_congelada, total_abonado, codigo_moneda, estado_pago)
                VALUES (?, ?, NULL, NULL, 0.00, 'PEN', 'PENDIENTE')
                """, tenantPrincipal), UUID.randomUUID(), participanteSinAsignarId);

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".transacciones (id, cuenta_pago_id, fecha_registro, monto, codigo_moneda, tipo, estado, metodo_pago, numero_operacion)
                VALUES (?, ?, NOW(), 50.00, 'PEN', 'ABONO', 'ACTIVA', 'EFECTIVO', 'OP-001')
                """, tenantPrincipal), UUID.randomUUID(), cuentaId);

        UUID beneficioId = UUID.randomUUID();
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".beneficios (id, nombre, orden, estado) VALUES (?, 'Almuerzo Día 1', 1, TRUE)
                """, tenantPrincipal), beneficioId);

        staffId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO public.staff (id, documento_identidad, pin_acceso, nombre_completo, evento_id, estado_activo)
                VALUES (?, '44556677', 'hash', 'Staff Puerta', ?, TRUE)
                """, staffId, eventoId);

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".escaneos (id, participante_id, beneficio_id, staff_id, fecha_escaneo, estado, device_id)
                VALUES (?, ?, ?, ?, NOW(), TRUE, 'ANDROID-01')
                """, tenantPrincipal), UUID.randomUUID(), participanteConTodoId, beneficioId, staffId);
    }

    private void poblarDatosEventoViajes() {
        UUID partId = UUID.randomUUID();
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".participantes (id, respuestas_dinamicas, codigo_viaje, estado_general, estado_transporte, fecha_registro)
                VALUES (?, '{"nombres":"Lucía","apellidos":"Torres","nroDocumento":"88112233"}'::jsonb, 'VJ-990', 'CONFIRMADO', 'ASIGNADO', NOW())
                """, tenantViajes), partId);

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".informacion_viaje (id, participante_id, tipo_transporte, empresa_transporte, nro_vuelo, lugar_llegada, fecha_llegada)
                VALUES (?, ?, 'AEREO', 'LATAM', 'LA2020', 'Lima', NOW())
                """, tenantViajes), UUID.randomUUID(), partId);
    }

    private FiltroReporteRequest filtroVacio() {
        return new FiltroReporteRequest(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("Catálogo refleja módulos activos y columnas dinámicas reales de campos_formulario")
    void catalogoDinamicoYDisponibilidadModulos() {
        CatalogoReportesResponseDTO catalogo = reporteExportService.obtenerCatalogo(eventoId);
        assertFalse(catalogo.reportes().isEmpty());
        assertEquals(TipoReporteEnum.CONSOLIDADO, catalogo.reportes().get(0).tipo(),
                "CONSOLIDADO debe ser el primer reporte por defecto");
        Set<TipoReporteEnum> tipos = catalogo.reportes().stream()
                .map(d -> d.tipo())
                .collect(Collectors.toSet());

        assertTrue(tipos.containsAll(Set.of(
                TipoReporteEnum.ASISTENTES,
                TipoReporteEnum.CONSOLIDADO,
                TipoReporteEnum.PAGOS,
                TipoReporteEnum.MOVIMIENTOS,
                TipoReporteEnum.CHECKIN,
                TipoReporteEnum.GRUPOS,
                TipoReporteEnum.HOTELES
        )));
        assertFalse(tipos.contains(TipoReporteEnum.VIAJES), "Módulo VIAJES inactivo no debe aparecer");

        var asistentes = catalogo.reportes().stream()
                .filter(d -> d.tipo() == TipoReporteEnum.ASISTENTES)
                .findFirst()
                .orElseThrow();

        assertEquals(2L, asistentes.totalRegistros());
        List<String> keys = asistentes.columnas().stream().map(ColumnaReporteDTO::key).toList();
        assertTrue(keys.containsAll(List.of("tipoDocumento", "nroDocumento", "nombres", "apellidos", "pais", "talla_polo", "hobbies", "estadoGeneral", "fechaRegistro")));
        assertFalse(keys.contains("telefono"), "No debe inventar columnas no configuradas en campos_formulario");
        assertFalse(keys.contains("fechaNacimiento"), "No debe inventar columnas no configuradas en campos_formulario");

        var consolidado = catalogo.reportes().stream()
                .filter(d -> d.tipo() == TipoReporteEnum.CONSOLIDADO)
                .findFirst()
                .orElseThrow();
        List<String> consolidadoKeys = consolidado.columnas().stream().map(ColumnaReporteDTO::key).toList();
        assertFalse(consolidadoKeys.contains("codigoViaje"), "Consolidado no debe incluir columnas de VIAJES si está inactivo");
        assertTrue(consolidadoKeys.contains("totalEscaneos"), "Consolidado debe incluir Check-Ins si CHECKIN está activo");
        assertTrue(consolidado.filtrosDisponibles().contains("beneficio"), "Consolidado debe permitir filtrar por beneficio");
    }

    @Test
    @DisplayName("Ejecuta vista previa real en todos los reportes activos y respeta filtros dinámicos")
    void vistaPreviaTodosLosReportes() {
        CatalogoReportesResponseDTO catalogo = reporteExportService.obtenerCatalogo(eventoId);

        // ASISTENTES con búsqueda por campo dinámico (talla_polo = XL)
        FiltroReporteRequest filtroSearch = new FiltroReporteRequest("XL", null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        VistaPreviaReporteResponseDTO asistentes = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.ASISTENTES, filtroSearch, 0, 25);
        assertEquals(1L, asistentes.totalRegistros());
        assertEquals("Ana", asistentes.filas().get(0).get("nombres"));
        assertEquals("Perú", asistentes.filas().get(0).get("pais"));
        assertEquals("Música, Teatro", asistentes.filas().get(0).get("hobbies"));

        // CONSOLIDADO completo + múltiples estados + filtro cruzado por beneficio
        VistaPreviaReporteResponseDTO consolidado = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.CONSOLIDADO, filtroVacio(), 0, 25);
        assertEquals(2L, consolidado.totalRegistros());

        FiltroReporteRequest filtroMultiGeneral = new FiltroReporteRequest(
                null, List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.INSCRITO), null, null,
                null, null, null, null, null, null, null, null, null, null, null);
        assertEquals(2L, reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.CONSOLIDADO, filtroMultiGeneral, 0, 25).totalRegistros());

        UUID beneficioId = catalogo.beneficios().get(0).id();
        FiltroReporteRequest filtroConsolidadoBeneficio = new FiltroReporteRequest(
                null, null, null, null, null, null, null, null, null, null, beneficioId, null, null, null, null);
        VistaPreviaReporteResponseDTO consolidadoBeneficio = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.CONSOLIDADO, filtroConsolidadoBeneficio, 0, 25);
        assertEquals(1L, consolidadoBeneficio.totalRegistros());
        assertEquals(1L, consolidadoBeneficio.filas().get(0).get("totalEscaneos"));

        // PAGOS: sinTarifa=true vs estadoPago=PARCIAL vs combinación (PARCIAL + sinTarifa)
        FiltroReporteRequest filtroSinTarifa = new FiltroReporteRequest(null, null, null, true, null, null, null, null, null, null, null, null, null, null, null);
        VistaPreviaReporteResponseDTO pagosSinTarifa = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.PAGOS, filtroSinTarifa, 0, 25);
        assertEquals(1L, pagosSinTarifa.totalRegistros());
        assertEquals("SIN_TARIFA", pagosSinTarifa.filas().get(0).get("estadoPago"));

        FiltroReporteRequest filtroParcial = new FiltroReporteRequest(null, null, List.of(EstadoPagoEnum.PARCIAL), false, null, null, null, null, null, null, null, null, null, null, null);
        VistaPreviaReporteResponseDTO pagosParcial = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.PAGOS, filtroParcial, 0, 25);
        assertEquals(1L, pagosParcial.totalRegistros());
        assertEquals(new BigDecimal("150.00"), pagosParcial.filas().get(0).get("saldoPendiente"));

        FiltroReporteRequest filtroPagoCombinado = new FiltroReporteRequest(null, null, List.of(EstadoPagoEnum.PARCIAL), true, null, null, null, null, null, null, null, null, null, null, null);
        assertEquals(2L, reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.PAGOS, filtroPagoCombinado, 0, 25).totalRegistros());

        // MOVIMIENTOS
        VistaPreviaReporteResponseDTO movimientos = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.MOVIMIENTOS, filtroVacio(), 0, 25);
        assertEquals(1L, movimientos.totalRegistros());
        assertEquals("OP-001", movimientos.filas().get(0).get("numeroOperacion"));

        // CHECKIN
        VistaPreviaReporteResponseDTO checkin = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.CHECKIN, filtroVacio(), 0, 25);
        assertEquals(1L, checkin.totalRegistros());
        assertEquals("Almuerzo Día 1", checkin.filas().get(0).get("beneficioNombre"));
        assertEquals("Staff Puerta", checkin.filas().get(0).get("staffNombre"));

        // GRUPOS (incluyendo sinGrupo=true)
        FiltroReporteRequest filtroSinGrupo = new FiltroReporteRequest(null, null, null, null, null, null, null, true, null, null, null, null, null, null, null);
        VistaPreviaReporteResponseDTO sinGrupo = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.GRUPOS, filtroSinGrupo, 0, 25);
        assertEquals(1L, sinGrupo.totalRegistros());

        // HOTELES (incluyendo sinHabitacion=true)
        FiltroReporteRequest filtroSinHab = new FiltroReporteRequest(null, null, null, null, null, null, null, null, null, true, null, null, null, null, null);
        VistaPreviaReporteResponseDTO sinHab = reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.HOTELES, filtroSinHab, 0, 25);
        assertEquals(1L, sinHab.totalRegistros());

        // VIAJES en segundo evento FINALIZADO con viajesActivo=true
        FiltroReporteRequest filtroAereo = new FiltroReporteRequest(null, null, null, null, null, null, null, null, null, null, null, MedTransporteEnum.AEREO, null, null, null);
        VistaPreviaReporteResponseDTO viajes = reporteExportService.obtenerVistaPrevia(eventoViajesId, TipoReporteEnum.VIAJES, filtroAereo, 0, 25);
        assertEquals(1L, viajes.totalRegistros());
        assertEquals("LA2020", viajes.filas().get(0).get("nroVuelo"));
    }

    @Test
    @DisplayName("Exporta PDF, XLSX y XML reales con datos dinámicos y rechaza eventos/módulos no disponibles")
    void exportarFormatosYValidarDisponibilidad() throws Exception {
        ReporteExportResult pdf = reporteExportService.exportar(eventoId, TipoReporteEnum.CONSOLIDADO, FormatoReporteEnum.PDF, filtroVacio());
        assertEquals("%PDF", new String(pdf.contenido(), 0, 4, StandardCharsets.US_ASCII));

        ReporteExportResult xlsx = reporteExportService.exportar(eventoId, TipoReporteEnum.ASISTENTES, FormatoReporteEnum.XLSX, filtroVacio());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx.contenido()))) {
            assertEquals(1, wb.getNumberOfSheets());
        }

        ReporteExportResult xml = reporteExportService.exportar(eventoId, TipoReporteEnum.PAGOS, FormatoReporteEnum.XML, filtroVacio());
        var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.contenido()));
        assertEquals("Powered by Zendov", doc.getElementsByTagName("generadoPor").item(0).getTextContent());

        // Módulo inactivo -> 400 BadRequestException
        assertThrows(BadRequestException.class,
                () -> reporteExportService.obtenerVistaPrevia(eventoId, TipoReporteEnum.VIAJES, filtroVacio(), 0, 25));

        // Evento inactivo (activo=false) -> 404 ResourceNotFoundException
        assertThrows(ResourceNotFoundException.class,
                () -> reporteExportService.obtenerCatalogo(eventoInactivoId));
        assertThrows(ResourceNotFoundException.class,
                () -> reporteExportService.obtenerVistaPrevia(eventoInactivoId, TipoReporteEnum.ASISTENTES, filtroVacio(), 0, 25));
        assertThrows(ResourceNotFoundException.class,
                () -> reporteExportService.exportar(eventoInactivoId, TipoReporteEnum.ASISTENTES, FormatoReporteEnum.PDF, filtroVacio()));
    }
}
