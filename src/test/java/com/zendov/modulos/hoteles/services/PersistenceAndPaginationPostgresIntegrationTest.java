package com.zendov.modulos.hoteles.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.fotochecks.dtos.BadgeExportRequestDTO;
import com.zendov.modulos.fotochecks.services.BadgeParticipantQueryService;
import com.zendov.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelResponseDTO;
import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.pagos.dtos.TarifaResponseDTO;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("A-04 & A-09 Probe (PostgreSQL real): Keyset cursor pagination (>200 filas), BadgeParticipantQueryService y HotelService.eliminarHotel")
class PersistenceAndPaginationPostgresIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantMigrationService tenantMigrationService;
    @Autowired
    private TenantRunner tenantRunner;
    @Autowired
    private EventoRepository eventoRepository;
    @Autowired
    private TarifaConfigService tarifaConfigService;
    @Autowired
    private HotelService hotelService;
    @Autowired
    private BadgeParticipantQueryService badgeParticipantQueryService;
    @Autowired
    private UserRepository userRepository;

    private String testTenant;
    private UUID eventoId;
    private UUID organizerId;

    @BeforeEach
    void setUp() {
        UsersEntity organizer = userRepository.saveAndFlush(UsersEntity.builder()
                .nombre("Probe")
                .apellidos("Org")
                .email("probe-org-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test")
                .password("$2a$10$dummyhashfortestingonly123456789012345678901234567890")
                .estado(1)
                .rol("ORGANIZADOR")
                .tokenVersion(1)
                .build());
        organizerId = organizer.getUserId();
        testTenant = "evt_probe_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        tenantMigrationService.initDatabaseForTenant(testTenant);

        EventoEntity evento = new EventoEntity();
        evento.setTenantId(testTenant);
        evento.setNombre("Evento Probe Real PG");
        evento.setSlug("probe-" + UUID.randomUUID().toString().substring(0, 8));
        evento.setOrganizadorId(organizerId);
        evento.setActivo(true);
        evento.setConfiguration(EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(true)
                .hotelesActivo(true)
                .fotochecksActivo(true)
                .build());
        evento = eventoRepository.saveAndFlush(evento);
        eventoId = evento.getId();

        CustomUserDetails principal = new CustomUserDetails(organizerId, "probe-org@zendov.test", "USER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        if (eventoId != null) {
            try {
                eventoRepository.deleteById(eventoId);
            } catch (Exception ignored) {
            }
        }
        if (testTenant != null && testTenant.matches("evt_probe_[a-f0-9]{16}")) {
            try {
                jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + testTenant + "\" CASCADE");
            } catch (Exception ignored) {
            }
        }
        if (organizerId != null) {
            try {
                userRepository.deleteById(organizerId);
            } catch (Exception ignored) {
            }
        }
    }

    @Test
    @DisplayName("A-04 (PostgreSQL real): TarifaConfigService pagina >200 filas con keyset cursor mezclando totalAbonado=0 y totalAbonado>0")
    void tarifaConfigKeysetPaginationRealPostgresAcross205MixedRows() {
        // Insertar 205 UUIDs ordenados determinísticamente para controlar qué fila cae en la posición 200
        List<UUID> sortedIds = new ArrayList<>();
        for (int i = 0; i < 205; i++) {
            sortedIds.add(UUID.randomUUID());
        }
        Collections.sort(sortedIds);

        String insertPartSql = String.format("""
                INSERT INTO "%s".participantes
                    (id, respuestas_dinamicas, estado_general, estado_pago, categoria_tarifa, fecha_registro, created_at, updated_at)
                VALUES (?, '{"nombres":"P"}'::jsonb, 'INSCRITO', ?, ?, NOW(), NOW(), NOW())
                """, testTenant);
        String insertCuentaSql = String.format("""
                INSERT INTO "%s".cuenta_pago
                    (id, participante_id, tarifa_estimada, tarifa_congelada, total_abonado, codigo_moneda, estado_pago, version, created_at)
                VALUES (?, ?, 150.00, ?, ?, 'PEN', ?, 0, NOW())
                """, testTenant);

        // Filas 0..149: totalAbonado = 0, categoria = "VIP_OLD"
        // Filas 150..204 (incluyendo la fila #200 al borde del lote): totalAbonado = 50.00, categoria = "VIP_OLD"
        // Además 5 filas con cuenta sin abonos que entran en sincronizarCuentasPendientes
        for (int i = 0; i < 205; i++) {
            UUID pid = sortedIds.get(i);
            boolean conAbono = (i >= 150 && i < 202); // Fila #199 (200ma fila) tiene abono > 0!
            jdbcTemplate.update(insertPartSql, pid, conAbono ? "PARCIAL" : "PENDIENTE", "VIP_OLD");
            jdbcTemplate.update(
                    insertCuentaSql,
                    UUID.randomUUID(),
                    pid,
                    conAbono ? new BigDecimal("150.00") : null,
                    conAbono ? new BigDecimal("50.00") : BigDecimal.ZERO,
                    conAbono ? "PARCIAL" : "PENDIENTE");
        }

        // 1. crearTarifa ejecuta sincronizarCuentasPendientes (findActivePendingSyncKeyset con :lastId = null -> batch)
        TarifaResponseDTO creada = tenantRunner.runInTenantContext(testTenant, () ->
                tarifaConfigService.crearTarifa(new TarifaRequestDTO(
                        "BASE_NUEVA",
                        Map.of(MonedasEnum.PEN, new BigDecimal("80.00")),
                        LocalDate.now().minusDays(1),
                        LocalDate.now().plusDays(10),
                        true,
                        1,
                        List.of(),
                        "Base"))
        );
        assertNotNull(creada.id());

        // Verificar que todas las 153 cuentas con totalAbonado=0 (0..149 y 202..204) pasaron a BASE_NUEVA,
        // mientras las 52 cuentas con totalAbonado=50 (150..201) mantuvieron VIP_OLD y 150.00
        Integer updatedToBase = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".participantes WHERE categoria_tarifa = 'BASE_NUEVA'", testTenant),
                Integer.class);
        Integer keptVipOld = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".participantes WHERE categoria_tarifa = 'VIP_OLD'", testTenant),
                Integer.class);
        assertEquals(153, updatedToBase);
        assertEquals(52, keptVipOld);

        // 2. Ahora forzamos 205 filas con categoria_tarifa = 'VIP_TARGET', donde las filas 100..201 tienen abono > 0
        // (es decir, el lote 1 de 200 tiene 100 modificables y 100 con abono > 0, incluyendo el 200avo elemento),
        // y las filas 202..204 tienen abono = 0, y probamos eliminarTarifa('VIP_TARGET')!
        jdbcTemplate.update(String.format("UPDATE \"%s\".participantes SET categoria_tarifa = 'VIP_TARGET'", testTenant));
        TarifaResponseDTO tarifaVipTarget = tenantRunner.runInTenantContext(testTenant, () ->
                tarifaConfigService.crearTarifa(new TarifaRequestDTO(
                        "VIP_TARGET",
                        Map.of(MonedasEnum.PEN, new BigDecimal("200.00")),
                        LocalDate.now().minusDays(1),
                        LocalDate.now().plusDays(10),
                        false,
                        5,
                        List.of(),
                        "VIP"))
        );
        // Asegurar que tras crearTarifa las 205 vuelvan a tener VIP_TARGET antes de eliminarTarifa
        jdbcTemplate.update(String.format("UPDATE \"%s\".participantes SET categoria_tarifa = 'VIP_TARGET'", testTenant));

        tenantRunner.runInTenantContext(testTenant, () -> {
            tarifaConfigService.eliminarTarifa(tarifaVipTarget.id());
            return null;
        });

        // Las filas 202..204 (más allá de la página de 200!) deben haberse actualizado a BASE_NUEVA sin saltarse ni ciclar
        Integer baseAfterDelete = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".participantes WHERE categoria_tarifa = 'BASE_NUEVA'", testTenant),
                Integer.class);
        Integer vipTargetRemaining = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".participantes WHERE categoria_tarifa = 'VIP_TARGET'", testTenant),
                Integer.class);
        assertEquals(153, baseAfterDelete);
        assertEquals(52, vipTargetRemaining);
    }

    @Test
    @DisplayName("A-09 (PostgreSQL real): eliminarHotel rechaza si hay 1+ participante activo y permite si sólo hay participantes soft-deleted")
    void eliminarHotelPostgresActiveVsSoftDeletedParticipants() {
        HotelResponseDTO hotel = tenantRunner.runInTenantContext(testTenant, () ->
                hotelService.crearHotel(new HotelRequestDTO(
                        "Hotel Real PG",
                        "Av. Test 123",
                        List.of(new HabitacionRequestDTO("101", 4, "MIXTO", 18, 60, Map.of()))))
        );
        UUID hotelId = hotel.id();
        UUID roomId = hotel.habitaciones().get(0).id();
        UUID participantId = UUID.randomUUID();

        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".participantes
                    (id, respuestas_dinamicas, estado_general, habitacion_id, fecha_registro, created_at, updated_at, deleted_at)
                VALUES (?, '{"nombres":"Huesped"}'::jsonb, 'CONFIRMADO', ?, NOW(), NOW(), NOW(), NULL)
                """, testTenant), participantId, roomId);

        // 1. Con 1 participante activo -> rechaza con BadRequestException
        BadRequestException ex = assertThrows(BadRequestException.class, () ->
                tenantRunner.runInTenantContext(testTenant, () -> {
                    hotelService.eliminarHotel(hotelId);
                    return null;
                }));
        assertTrue(ex.getMessage().contains("1 participante(s) asignado(s)"));

        // 2. Soft-delete del participante (aún tiene habitacion_id apuntando a la habitación)
        jdbcTemplate.update(String.format(
                "UPDATE \"%s\".participantes SET deleted_at = ? WHERE id = ?", testTenant),
                Timestamp.valueOf("2026-06-01 12:00:00"), participantId);

        // Ahora eliminarHotel debe permitir el borrado sin fallo FK ni falso positivo de ocupación
        assertDoesNotThrow(() ->
                tenantRunner.runInTenantContext(testTenant, () -> {
                    hotelService.eliminarHotel(hotelId);
                    return null;
                }));

        Integer hotelesCount = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".hoteles WHERE id = ?", testTenant), Integer.class, hotelId);
        UUID habFkAfterDelete = jdbcTemplate.queryForObject(
                String.format("SELECT habitacion_id FROM \"%s\".participantes WHERE id = ?", testTenant), UUID.class, participantId);
        assertEquals(0, hotelesCount);
        assertNull(habFkAfterDelete, "ON DELETE SET NULL debe limpiar habitacion_id en participantes soft-deleted");
    }

    @Test
    @DisplayName("A-04 (PostgreSQL real): BadgeParticipantQueryService ejecuta consultas nativas paginadas por all/group/ids")
    void badgeParticipantQueryServiceNativeQueriesWorkOnPostgres() {
        UUID groupId = UUID.randomUUID();
        jdbcTemplate.update(String.format("""
                INSERT INTO "%s".grupos (id, nombre, genero, edad_minima, edad_maxima, capacidad_max, created_at, updated_at)
                VALUES (?, 'VIP', 'MIXTO', 18, 60, 10, NOW(), NOW())
                """, testTenant), groupId);

        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID pDeleted = UUID.randomUUID();
        String sql = String.format("""
                INSERT INTO "%s".participantes
                    (id, respuestas_dinamicas, estado_general, grupo_id, fecha_registro, created_at, updated_at, deleted_at)
                VALUES (?, '{"fullName":"Badge User"}'::jsonb, 'COMPLETADO', ?, NOW(), NOW(), NOW(), ?)
                """, testTenant);
        jdbcTemplate.update(sql, p1, groupId, null);
        jdbcTemplate.update(sql, p2, null, null);
        jdbcTemplate.update(sql, pDeleted, groupId, Timestamp.valueOf("2026-01-01 00:00:00"));

        tenantRunner.runInTenantContext(testTenant, () -> {
            var all = badgeParticipantQueryService.findEligible(new BadgeExportRequestDTO(null, null, true, null, null, null));
            assertEquals(2, all.size());

            var byGroup = badgeParticipantQueryService.findEligible(new BadgeExportRequestDTO(null, groupId, null, null, null, null));
            assertEquals(1, byGroup.size());
            assertEquals(p1, byGroup.get(0).participantId());

            var byIds = badgeParticipantQueryService.findEligible(new BadgeExportRequestDTO(List.of(p1, p2, pDeleted), null, null, null, null, null));
            assertEquals(2, byIds.size());
            return null;
        });
    }
}
