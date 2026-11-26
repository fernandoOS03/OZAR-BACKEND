package com.zendov.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.auth.dtos.ChangePasswordRequest;
import com.zendov.modulos.auth.dtos.LoginAdminRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.formularios.dtos.FormularioCampoBulkItemDTO;
import com.zendov.modulos.formularios.enums.TipoCampoEnum;
import com.zendov.modulos.grupos.dtos.GrupoRequestDTO;
import com.zendov.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.TarifaRequestDTO;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.scanner.dtos.CrearBeneficioRequestDTO;
import com.zendov.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.modulos.usuarios.entities.UsersEntity;
import com.zendov.modulos.usuarios.repositories.UserRepository;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.dtos.ViajeRegistroDTO;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.MetodoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.support.AbstractPostgresIntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PreProductionEndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private EventoRepository eventoRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdEventIds = new ArrayList<>();
    private final List<String> createdSchemas = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        for (UUID eventId : createdEventIds) {
            try {
                eventoRepository.deleteById(eventId);
            } catch (Exception ignored) {
            }
        }
        createdEventIds.clear();

        for (String schema : createdSchemas) {
            if (schema != null && schema.matches("evt_[a-z0-9_]+")) {
                try {
                    jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + schema + "\" CASCADE");
                } catch (Exception ignored) {
                }
            }
        }
        createdSchemas.clear();

        for (UUID userId : createdUserIds) {
            try {
                userRepository.deleteById(userId);
            } catch (Exception ignored) {
            }
        }
        createdUserIds.clear();

        try {
            jdbcTemplate.execute("DELETE FROM public.auth_login_rate_limits");
        } catch (Exception ignored) {
        }
    }

    private UsersEntity seedOrganizer(String email, String rawPassword, String nombre) {
        UsersEntity user = UsersEntity.builder()
                .nombre(nombre)
                .apellidos("PreProd")
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .estado(1)
                .rol("ORGANIZADOR")
                .tokenVersion(1)
                .build();
        UsersEntity saved = userRepository.saveAndFlush(user);
        createdUserIds.add(saved.getUserId());
        return saved;
    }

    private Cookie loginAs(String email, String rawPassword) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginAdminRequestDTO(email, rawPassword))))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("zendov_token");
        assertNotNull(cookie, "Login debe emitir cookie HttpOnly zendov_token");
        return cookie;
    }

    private EventoResponseDTO crearEventoFull(Cookie authCookie, String slugPrefix, boolean enableAllModules) throws Exception {
        EventoRequestDTO req = new EventoRequestDTO();
        req.setNombre("Evento E2E " + slugPrefix);
        req.setSlug(slugPrefix + "-" + UUID.randomUUID().toString().substring(0, 8));
        req.setRequierePagos(enableAllModules);
        req.setRequiereViajes(enableAllModules);
        req.setRequiereHoteles(enableAllModules);
        req.setRequiereGrupos(enableAllModules);
        req.setRequiereBoletos(false);
        req.setRequiereCorreos(false);
        req.setRequiereCheckin(enableAllModules);
        req.setRequiereFotochecks(enableAllModules);

        List<FormularioCampoBulkItemDTO> campos = List.of(
                new FormularioCampoBulkItemDTO(null, "nombres", "Nombres", TipoCampoEnum.TEXT, true, null, 1, true, null),
                new FormularioCampoBulkItemDTO(null, "apellidos", "Apellidos", TipoCampoEnum.TEXT, true, null, 2, true, null),
                new FormularioCampoBulkItemDTO(null, "nroDocumento", "Documento", TipoCampoEnum.TEXT, true, null, 3, true, null),
                new FormularioCampoBulkItemDTO(null, "email", "Correo", TipoCampoEnum.EMAIL, true, null, 4, true, null),
                new FormularioCampoBulkItemDTO(null, "pais", "País", TipoCampoEnum.TEXT, true, null, 5, false, null),
                new FormularioCampoBulkItemDTO(null, "genero", "Género", TipoCampoEnum.SELECT, true, objectMapper.valueToTree(List.of("FEMENINO", "MASCULINO")), 6, false, null),
                new FormularioCampoBulkItemDTO(null, "fechaNacimiento", "Fecha de Nacimiento", TipoCampoEnum.DATE, true, null, 7, false, null)
        );
        req.setCamposIniciales(campos);

        MvcResult res = mockMvc.perform(post("/api/v1/eventos")
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        EventoResponseDTO created = objectMapper.readValue(res.getResponse().getContentAsString(), EventoResponseDTO.class);
        createdEventIds.add(created.getId());
        createdSchemas.add(created.getTenantId());
        return created;
    }

    @Test
    @DisplayName("E2E 1: Ciclo de vida completo multi-módulo, concurrencia en abonos, check-in, reportes y revocación JWT")
    void certificacionCicloDeVidaCompletoEventoMultiModulo() throws Exception {
        String email = "org-e2e-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test";
        String initialPass = "InitPass2026!#";
        seedOrganizer(email, initialPass, "OrganizadorE2E");

        // 1. Login & /me
        Cookie authCookie = loginAs(email, initialPass);
        mockMvc.perform(get("/api/v1/auth/me").cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // 2. Crear evento full-module (V1__init_tenant + campos batch + canales de pago)
        EventoResponseDTO evento = crearEventoFull(authCookie, "e2e-full", true);
        UUID eventoId = evento.getId();
        String tenantId = evento.getTenantId();
        assertNotNull(tenantId);
        assertTrue(tenantId.startsWith("evt_"));

        Integer flywayV1Count = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".flyway_schema_history WHERE version = '1' AND success = true", tenantId),
                Integer.class);
        assertEquals(1, flywayV1Count);

        Integer canalesCount = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".canal_pago", tenantId),
                Integer.class);
        assertNotNull(canalesCount);
        assertTrue(canalesCount > 0, "Evento con pagos=true debe sembrar canales iniciales");

        // 3. Configurar tarifa base (100.00 PEN) y leer canal de pago
        TarifaRequestDTO tarifaReq = new TarifaRequestDTO(
                "General E2E",
                Map.of(MonedasEnum.PEN, new BigDecimal("100.00")),
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(15),
                true,
                1,
                List.of(),
                "Tarifa base certificación");

        mockMvc.perform(post("/api/v1/tarifas")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tarifaReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("General E2E"));

        MvcResult canalesRes = mockMvc.perform(get("/api/v1/pagos/canales/activos")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode canalesJson = objectMapper.readTree(canalesRes.getResponse().getContentAsString());
        assertTrue(canalesJson.isArray() && !canalesJson.isEmpty());
        UUID canalPagoId = UUID.fromString(canalesJson.get(0).get("id").asText());

        // 4. Registro público de participante (sin cookie)
        Map<String, Object> respuestas = new LinkedHashMap<>();
        respuestas.put("nombres", "Ana");
        respuestas.put("apellidos", "Gómez");
        respuestas.put("nroDocumento", "71234567");
        respuestas.put("email", "ana.gomez@zendov.test");
        respuestas.put("pais", "Peru");
        respuestas.put("genero", "FEMENINO");
        respuestas.put("fechaNacimiento", "2000-05-15");

        ViajeRegistroDTO viajeDto = new ViajeRegistroDTO(
                true,
                MedTransporteEnum.AEREO,
                "LATAM",
                "LA2026",
                LocalDateTime.now().plusDays(5).withNano(0),
                LocalDateTime.now().plusDays(8).withNano(0),
                null,
                "Lima");

        ParticipanteRegistroDTO registroDto = new ParticipanteRegistroDTO(respuestas, viajeDto, false);
        MvcResult regRes = mockMvc.perform(post("/api/v1/participantes")
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registroDto)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regRes.getResponse().getContentAsString());
        UUID participanteId = UUID.fromString(regJson.get("id").asText());
        String codigoViaje = regJson.get("codigoViaje").asText();
        assertNotNull(codigoViaje);
        assertFalse(codigoViaje.isBlank());

        // 5. Cuentas por cobrar y pago parcial + carrera concurrente
        MvcResult cuentasRes = mockMvc.perform(get("/api/v1/pagos/cuentas")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode cuentasContent = objectMapper.readTree(cuentasRes.getResponse().getContentAsString()).get("content");
        assertNotNull(cuentasContent);
        assertEquals(1, cuentasContent.size());
        UUID cuentaPagoId = UUID.fromString(cuentasContent.get(0).get("cuentaPagoId").asText());
        assertEquals("PENDIENTE", cuentasContent.get(0).get("estadoPago").asText());

        AbonoRequestDTO abonoParcial = new AbonoRequestDTO(
                cuentaPagoId,
                new BigDecimal("40.00"),
                "PEN",
                MetodoPagoEnum.TRANSFERENCIA_BANCARIA,
                "BCP",
                "OP-PARCIAL-001",
                canalPagoId);

        mockMvc.perform(post("/api/v1/pagos/cuentas/" + cuentaPagoId + "/abonos")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(abonoParcial)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("PARCIAL"));

        // Dos hilos concurrentes intentan abonar 60.00 PEN simultáneamente (saldo restante = 60.00)
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Callable<Integer>> tasks = List.of(
                () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    AbonoRequestDTO req = new AbonoRequestDTO(
                            cuentaPagoId, new BigDecimal("60.00"), "PEN",
                            MetodoPagoEnum.TRANSFERENCIA_BANCARIA, "BCP", "OP-RACE-1", canalPagoId);
                    return mockMvc.perform(post("/api/v1/pagos/cuentas/" + cuentaPagoId + "/abonos")
                                    .cookie(authCookie)
                                    .header("X-Tenant-ID", tenantId)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(req)))
                            .andReturn().getResponse().getStatus();
                },
                () -> {
                    readyLatch.countDown();
                    startLatch.await(5, TimeUnit.SECONDS);
                    AbonoRequestDTO req = new AbonoRequestDTO(
                            cuentaPagoId, new BigDecimal("60.00"), "PEN",
                            MetodoPagoEnum.TRANSFERENCIA_BANCARIA, "BCP", "OP-RACE-2", canalPagoId);
                    return mockMvc.perform(post("/api/v1/pagos/cuentas/" + cuentaPagoId + "/abonos")
                                    .cookie(authCookie)
                                    .header("X-Tenant-ID", tenantId)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(req)))
                            .andReturn().getResponse().getStatus();
                }
        );

        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(executor.submit(task));
        }
        assertTrue(readyLatch.await(5, TimeUnit.SECONDS));
        startLatch.countDown();

        int okCount = 0;
        int rejectedCount = 0;
        for (Future<Integer> future : futures) {
            int code = future.get(15, TimeUnit.SECONDS);
            if (code == 200) {
                okCount++;
            } else if (code >= 400) {
                rejectedCount++;
            }
        }
        executor.shutdownNow();

        assertEquals(1, okCount, "Exactamente un hilo debe consolidar el saldo restante de 60.00");
        assertEquals(1, rejectedCount, "El segundo hilo concurrente no debe provocar sobrepago");

        Map<String, Object> cuentaRow = jdbcTemplate.queryForMap(
                String.format("SELECT total_abonado, estado_pago FROM \"%s\".cuenta_pago WHERE id = ?", tenantId),
                cuentaPagoId);
        assertEquals(0, new BigDecimal("100.00").compareTo((BigDecimal) cuentaRow.get("total_abonado")));
        assertEquals("COMPLETADO", cuentaRow.get("estado_pago"));

        // 6. Grupos y asignación masiva
        GrupoRequestDTO grupoReq = new GrupoRequestDTO("Grupo Alfa", null, null, null, 10, null, Map.of());
        mockMvc.perform(post("/api/v1/grupos")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(grupoReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Grupo Alfa"));

        mockMvc.perform(post("/api/v1/grupos/asignar")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAsignados").value(1));

        // 7. Hoteles y asignación masiva
        HotelRequestDTO hotelReq = new HotelRequestDTO(
                "Hotel Central",
                "Av. Principal 123",
                List.of(new HabitacionRequestDTO("101", 4, null, null, null, Map.of())));
        mockMvc.perform(post("/api/v1/hoteles")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(hotelReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombre").value("Hotel Central"));

        mockMvc.perform(post("/api/v1/hoteles/asignar-masivo")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAsignados").value(1));

        // 8. Portal público de viajes: verificar + actualizar
        mockMvc.perform(post("/api/v1/viajes/verificar")
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new VerificarViajeDTO("71234567", codigoViaje))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participanteId").value(participanteId.toString()));

        ActualizarViajeDTO patchViaje = new ActualizarViajeDTO(
                "71234567",
                codigoViaje,
                MedTransporteEnum.AEREO,
                "LATAM",
                "LA9999",
                LocalDateTime.now().plusDays(5).withNano(0),
                LocalDateTime.now().plusDays(8).withNano(0),
                null,
                "Lima");
        mockMvc.perform(patch("/api/v1/viajes/" + participanteId)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchViaje)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nroVuelo").value("LA9999"));

        // 9. Staff, Beneficios, Escaneo y Sync Download
        MvcResult staffRes = mockMvc.perform(post("/api/v1/scanner/eventos/" + eventoId + "/staff")
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CrearStaffRequestDTO("44556677", "Carlos Staff"))))
                .andExpect(status().isCreated())
                .andReturn();
        String pinStaff = objectMapper.readTree(staffRes.getResponse().getContentAsString()).get("pinGenerado").asText();
        assertTrue(pinStaff.matches("^[0-9]{8}$"));

        MvcResult staffLoginRes = mockMvc.perform(post("/api/v1/scanner/auth")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StaffLoginRequestDTO("44556677", pinStaff))))
                .andExpect(status().isOk())
                .andReturn();
        String staffToken = objectMapper.readTree(staffLoginRes.getResponse().getContentAsString()).get("token").asText();
        assertNotNull(staffToken);

        MvcResult beneficioRes = mockMvc.perform(post("/api/v1/scanner/eventos/" + eventoId + "/beneficios")
                        .cookie(authCookie)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CrearBeneficioRequestDTO("Ingreso General", 1))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID beneficioId = UUID.fromString(objectMapper.readTree(beneficioRes.getResponse().getContentAsString()).get("id").asText());

        RegistrarEscaneoRequestDTO escaneoReq = new RegistrarEscaneoRequestDTO(
                beneficioId, "71234567", codigoViaje, participanteId);
        mockMvc.perform(post("/api/v1/scanner/escaneos")
                        .header("Authorization", "Bearer " + staffToken)
                        .header("X-Tenant-ID", tenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(escaneoReq)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/scanner/sync/download/" + eventoId)
                        .header("Authorization", "Bearer " + staffToken)
                        .header("X-Tenant-ID", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventoId").value(eventoId.toString()));

        // 10. Dashboard reportes con datos agregados reales
        mockMvc.perform(get("/api/v1/reportes/dashboard/" + eventoId)
                        .cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumen.totalInscripciones").value(1));

        // 11. Cambio de contraseña revoca inmediatamente la cookie emitida previamente
        mockMvc.perform(patch("/api/v1/auth/password")
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangePasswordRequest(initialPass, "NewStrongPass2026!#"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/auth/me").cookie(authCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("E2E 2: Aislamiento estricto multi-tenant impide acceso cruzado entre organizadores (403)")
    void aislamientoEstrictoMultiTenantImpideAccesoCruzadoEntreOrganizadores() throws Exception {
        String pass = "TenantGuard2026!#";
        String emailA = "org-a-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test";
        String emailB = "org-b-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test";
        seedOrganizer(emailA, pass, "OrganizadorA");
        seedOrganizer(emailB, pass, "OrganizadorB");

        Cookie cookieA = loginAs(emailA, pass);
        Cookie cookieB = loginAs(emailB, pass);

        EventoResponseDTO eventoA = crearEventoFull(cookieA, "e2e-iso-a", true);
        UUID eventoIdA = eventoA.getId();
        String tenantA = eventoA.getTenantId();

        mockMvc.perform(get("/api/v1/tarifas")
                        .cookie(cookieB)
                        .header("X-Tenant-ID", tenantA))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/participantes")
                        .cookie(cookieB)
                        .header("X-Tenant-ID", tenantA))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/reportes/dashboard/" + eventoIdA)
                        .cookie(cookieB))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/scanner/eventos/" + eventoIdA + "/beneficios")
                        .cookie(cookieB)
                        .header("X-Tenant-ID", tenantA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CrearBeneficioRequestDTO("Intruso", 1))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("E2E 3: Evento minimalista sin pagos no siembra canales y bloquea módulos deshabilitados")
    void eventoMinimalistaSinPagosNoSiembraCanalesYBloqueaEndpointsDeModuloInactivo() throws Exception {
        String email = "org-min-" + UUID.randomUUID().toString().substring(0, 8) + "@zendov.test";
        String pass = "MinimalPass2026!#";
        seedOrganizer(email, pass, "OrganizadorMinimal");

        Cookie cookie = loginAs(email, pass);
        EventoResponseDTO eventoMin = crearEventoFull(cookie, "e2e-min", false);
        String tenantMin = eventoMin.getTenantId();

        Integer canalesCount = jdbcTemplate.queryForObject(
                String.format("SELECT COUNT(*) FROM \"%s\".canal_pago", tenantMin),
                Integer.class);
        assertEquals(0, canalesCount, "Evento con requierePagos=false debe mantener 0 filas en canal_pago");

        mockMvc.perform(get("/api/v1/tarifas")
                        .cookie(cookie)
                        .header("X-Tenant-ID", tenantMin))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/grupos")
                        .cookie(cookie)
                        .header("X-Tenant-ID", tenantMin))
                .andExpect(status().isForbidden());
    }
}
