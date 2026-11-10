package com.zendov.core.security;

import com.zendov.core.exceptions.GlobalExceptionHandler;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.core.security.jwt.JwtDenylistService;
import com.zendov.core.security.jwt.JwtFilter;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.participantes.controllers.ParticipantController;
import com.zendov.modulos.participantes.services.ParticipantService;
import com.zendov.modulos.reportes.controllers.ReportesController;
import com.zendov.modulos.reportes.dtos.DashboardResponse;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.modulos.scanner.controllers.SyncController;
import com.zendov.modulos.scanner.services.SyncService;
import com.zendov.modulos.viajes.controllers.ViajeController;
import com.zendov.modulos.viajes.services.ViajeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Test de Integración Multi-Tenant y Prevención de Accesos Horizontales (IDOR).
 * Verifica rigurosamente el modelo OWNER-ONLY:
 * 1. Usuario A (dueño de evt_a) intentando usar X-Tenant-ID: evt_b recibe 403 Forbidden.
 * 2. Usuario A intentando GET /api/v1/reportes/dashboard/{idEventoB} recibe 403 Forbidden.
 * 3. Usuario A intentando GET /api/v1/sync/download/{idEventoB} recibe 403 Forbidden.
 * 4. Staff token con tenant_id=evt_a intentando operar sobre evt_b recibe 403 Forbidden.
 * 5. Acceso legítimo de Usuario A a su propio evento evt_a es permitido.
 */
@ExtendWith(MockitoExtension.class)
class TenantCrossAccessSecurityIntegrationTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private TenantMigrationService tenantMigrationService;

    @Mock
    private JwtDenylistService jwtDenylistService;

    @Mock
    private ParticipantService participantService;

    @Mock
    private ReportesService reportesService;

    @Mock
    private SyncService syncService;

    @Mock
    private ViajeService viajeService;

    private JwtUtil jwtUtil;
    private JwtFilter jwtFilter;
    private TenantFilter tenantFilter;
    private TenantOwnershipGuard tenantOwnershipGuard;

    private MockMvc mockMvc;

    private final UUID userAId = UUID.randomUUID();
    private final UUID userBId = UUID.randomUUID();

    private final UUID eventoAId = UUID.randomUUID();
    private final UUID eventoBId = UUID.randomUUID();

    private final String tenantA = "evt_a";
    private final String tenantB = "evt_b";

    private String tokenUserA;
    private String tokenUserB;
    private String tokenStaffA;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();

        // 1. Inicializar JwtUtil real con clave HMAC de 256 bits
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA",
                "0123456789012345678901234567890123456789012345678901234567890123");
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 3600000L);
        jwtUtil.init();

        // 2. Inicializar JwtFilter
        when(jwtDenylistService.isRevoked(any())).thenReturn(false);
        jwtFilter = new JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);

        // 3. Inicializar Guard y TenantFilter
        tenantOwnershipGuard = new TenantOwnershipGuard(jdbcTemplate);
        tenantFilter = new TenantFilter(jdbcTemplate, tenantMigrationService, tenantOwnershipGuard);

        // 4. Configurar MockMvc con controladores reales, GlobalExceptionHandler y la cadena de filtros en orden
        ParticipantController participantController = new ParticipantController(participantService);
        ReportesController reportesController = new ReportesController(reportesService, tenantOwnershipGuard);
        SyncController syncController = new SyncController(syncService, tenantOwnershipGuard);
        ViajeController viajeController = new ViajeController(viajeService);

        mockMvc = MockMvcBuilders
                .standaloneSetup(participantController, reportesController, syncController, viajeController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .addFilters(jwtFilter, tenantFilter)
                .build();

        // 5. Configurar tokens de prueba
        Map<String, Object> userAClaims = new HashMap<>();
        userAClaims.put("userId", userAId.toString());
        userAClaims.put("token_type", "USER");
        userAClaims.put("rol", "USER");
        userAClaims.put("email", "usera@example.com");
        tokenUserA = jwtUtil.generarToken(userAId.toString(), userAClaims);

        Map<String, Object> userBClaims = new HashMap<>();
        userBClaims.put("userId", userBId.toString());
        userBClaims.put("token_type", "USER");
        userBClaims.put("rol", "USER");
        userBClaims.put("email", "userb@example.com");
        tokenUserB = jwtUtil.generarToken(userBId.toString(), userBClaims);

        Map<String, Object> staffAClaims = new HashMap<>();
        staffAClaims.put("token_type", "STAFF");
        staffAClaims.put("rol", "STAFF_SCANNER");
        staffAClaims.put("evento_id", eventoAId.toString());
        staffAClaims.put("tenant_id", tenantA);
        tokenStaffA = jwtUtil.generarToken(UUID.randomUUID().toString(), staffAClaims);

        // 6. Configurar mock de public.eventos en jdbcTemplate
        lenient().when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    Object arg0 = invocation.getArgument(2);
                    if (tenantA.equalsIgnoreCase(String.valueOf(arg0)) || eventoAId.toString().equalsIgnoreCase(String.valueOf(arg0))) {
                        return List.of(tenantA);
                    } else if (tenantB.equalsIgnoreCase(String.valueOf(arg0)) || eventoBId.toString().equalsIgnoreCase(String.valueOf(arg0))) {
                        return List.of(tenantB);
                    }
                    return Collections.emptyList();
                });

        lenient().when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    Object[] args = invocation.getArguments();
                    Object key = args.length > 2 ? args[2] : null;

                    if (eventoAId.equals(key) || tenantA.equalsIgnoreCase(String.valueOf(key))) {
                        return new TenantOwnershipGuard.EventMetadata(eventoAId, tenantA, userAId, true, System.currentTimeMillis());
                    } else if (eventoBId.equals(key) || tenantB.equalsIgnoreCase(String.valueOf(key))) {
                        return new TenantOwnershipGuard.EventMetadata(eventoBId, tenantB, userBId, true, System.currentTimeMillis());
                    }
                    throw new org.springframework.dao.EmptyResultDataAccessException(1);
                });

        lenient().when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any(UUID.class)))
                .thenAnswer(invocation -> {
                    UUID key = invocation.getArgument(2);
                    if (eventoAId.equals(key)) {
                        return new TenantOwnershipGuard.EventMetadata(eventoAId, tenantA, userAId, true, System.currentTimeMillis());
                    } else if (eventoBId.equals(key)) {
                        return new TenantOwnershipGuard.EventMetadata(eventoBId, tenantB, userBId, true, System.currentTimeMillis());
                    }
                    throw new org.springframework.dao.EmptyResultDataAccessException(1);
                });

        lenient().when(jdbcTemplate.queryForObject(anyString(), any(RowMapper.class), any(String.class), any(String.class)))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(2);
                    if (tenantA.equalsIgnoreCase(key)) {
                        return new TenantOwnershipGuard.EventMetadata(eventoAId, tenantA, userAId, true, System.currentTimeMillis());
                    } else if (tenantB.equalsIgnoreCase(key)) {
                        return new TenantOwnershipGuard.EventMetadata(eventoBId, tenantB, userBId, true, System.currentTimeMillis());
                    }
                    throw new org.springframework.dao.EmptyResultDataAccessException(1);
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    @DisplayName("1. Usuario A con X-Tenant-ID: evt_b recibe HTTP 403 Forbidden estático al llamar a GET /api/v1/participantes")
    void testUsuarioACrossTenantHeaderEvtBRecibe403() throws Exception {
        mockMvc.perform(get("/api/v1/participantes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .header("X-Tenant-ID", tenantB)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\": \"Tenant inválido o no autorizado\"}"));

        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe quedar contaminado tras rechazo 403");
        verify(participantService, never()).listarTodos();
    }

    @Test
    @DisplayName("2. Usuario A intentando GET /api/v1/reportes/dashboard/{idEventoB} recibe HTTP 403 Forbidden")
    void testUsuarioAConsultaDashboardEventoBRecibe403() throws Exception {
        mockMvc.perform(get("/api/v1/reportes/dashboard/" + eventoBId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Tenant inválido o no autorizado")));

        verify(reportesService, never()).obtenerDashboard(any());
    }

    @Test
    @DisplayName("3. Usuario A intentando GET /api/v1/sync/download/{idEventoB} recibe HTTP 403 Forbidden")
    void testUsuarioADownloadSyncEventoBRecibe403() throws Exception {
        mockMvc.perform(get("/sync/download/" + eventoBId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Tenant inválido o no autorizado")));

        verify(syncService, never()).descargarEstadoConsolidado(any(), any());
    }

    @Test
    @DisplayName("4. Staff token de evt_a intentando enviar X-Tenant-ID: evt_b recibe HTTP 403 Forbidden")
    void testStaffCrossTenantDiscrepancyRecibe403() throws Exception {
        mockMvc.perform(get("/api/v1/participantes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenStaffA)
                        .header("X-Tenant-ID", tenantB)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\": \"Tenant inválido o no autorizado\"}"));

        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe quedar fijado");
    }

    @Test
    @DisplayName("5. Usuario A accediendo a sus propios recursos en evt_a es autorizado correctamente")
    void testUsuarioAAccessOwnTenantEvtAIsAuthorized() throws Exception {
        when(participantService.listarTodos()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/participantes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .header("X-Tenant-ID", tenantA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(participantService, times(1)).listarTodos();
        assertNull(TenantContext.getCurrentTenant(), "TenantContext debe quedar limpio tras la petición exitosa");
    }

    @Test
    @DisplayName("6. Usuario A consultando dashboard de su propio eventoA es autorizado")
    void testUsuarioAConsultaDashboardEventoAIsAuthorized() throws Exception {
        when(reportesService.obtenerDashboard(eventoAId)).thenReturn(new DashboardResponse(null, null, null, null, null, null, null));

        mockMvc.perform(get("/api/v1/reportes/dashboard/" + eventoAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(reportesService, times(1)).obtenerDashboard(eventoAId);
    }

    @Test
    @DisplayName("7. (C-02) Usuario A con X-Tenant-ID: evt_b recibe HTTP 403 Forbidden al llamar a GET /api/v1/participantes/viaje")
    void testUsuarioACrossTenantHeaderEvtBEnParticipantesViajeRecibe403() throws Exception {
        mockMvc.perform(get("/api/v1/participantes/viaje")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .header("X-Tenant-ID", tenantB)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\": \"Tenant inválido o no autorizado\"}"));

        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe quedar contaminado tras rechazo 403");
        verify(viajeService, never()).listarViajes();
    }

    @Test
    @DisplayName("8. (C-02) Usuario A con X-Tenant-ID: evt_b recibe HTTP 403 Forbidden al llamar a GET /api/v1/viajes")
    void testUsuarioACrossTenantHeaderEvtBEnViajesRecibe403() throws Exception {
        mockMvc.perform(get("/api/v1/viajes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .header("X-Tenant-ID", tenantB)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\": \"Tenant inválido o no autorizado\"}"));

        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe quedar contaminado tras rechazo 403");
        verify(viajeService, never()).listarViajes();
    }

    @Test
    @DisplayName("9. (C-02) Usuario A accediendo a GET /api/v1/participantes/viaje en su propio eventoA es autorizado")
    void testUsuarioAAccessOwnTenantEvtAEnViajesIsAuthorized() throws Exception {
        when(viajeService.listarViajes()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/participantes/viaje")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenUserA)
                        .header("X-Tenant-ID", tenantA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        verify(viajeService, times(1)).listarViajes();
        assertNull(TenantContext.getCurrentTenant(), "TenantContext debe quedar limpio tras la petición exitosa");
    }
}