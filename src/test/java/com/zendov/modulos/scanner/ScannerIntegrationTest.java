package com.zendov.modulos.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import jakarta.servlet.http.HttpServletResponse;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantFilter;
import com.zendov.core.multitenancy.TenantMigrationService;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.HistorialEscaneoProjection;
import com.zendov.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;
import com.zendov.modulos.scanner.services.EscaneoService;
import com.zendov.modulos.scanner.services.HistorialEscaneoService;
import com.zendov.modulos.scanner.services.StaffService;

import io.jsonwebtoken.Claims;

@ExtendWith(MockitoExtension.class)
class ScannerIntegrationTest {

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private BeneficioRepository beneficioRepository;

    @Mock
    private EscaneoRepository escaneoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private TenantMigrationService tenantMigrationService;

    private JwtUtil jwtUtil;
    private com.zendov.core.security.jwt.JwtFilter jwtFilter;
    private StaffService staffService;
    private EscaneoService escaneoService;
    private HistorialEscaneoService historialEscaneoService;
    private TenantFilter tenantFilter;

    private UUID eventoId;
    private String tenantId;
    private EventoEntity evento;
    private StaffEntity staff;
    private BeneficioEntity beneficio;
    private ParticipantsEntity participante;

    @BeforeEach
    void setUp() {
        // Inicializar JwtUtil real con clave de test
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "CLAVE_SECRETA",
                "0123456789012345678901234567890123456789012345678901234567890123");
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 3600000L);
        jwtUtil.init();

        com.zendov.core.security.jwt.JwtDenylistService jwtDenylistService = mock(com.zendov.core.security.jwt.JwtDenylistService.class);
        org.mockito.Mockito.lenient().when(jwtDenylistService.isRevoked(any())).thenReturn(false);
        jwtFilter = new com.zendov.core.security.jwt.JwtFilter();
        ReflectionTestUtils.setField(jwtFilter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(jwtFilter, "jwtDenylistService", jwtDenylistService);

        // Inicializar servicios con componentes reales y mocks
        staffService = new StaffService(staffRepository, eventoRepository, passwordEncoder, jwtUtil, tenantRunner);
        escaneoService = new EscaneoService(beneficioRepository, escaneoRepository, participantRepository,
                staffRepository, tenantRunner, new SecurityHelper());
        historialEscaneoService = new HistorialEscaneoService(eventoRepository, escaneoRepository, tenantRunner,
                participantRepository, beneficioRepository);
        TenantOwnershipGuard tenantOwnershipGuard = new TenantOwnershipGuard(jdbcTemplate);
        tenantFilter = new TenantFilter(jdbcTemplate, tenantMigrationService, tenantOwnershipGuard);

        // Configuración de entidades de prueba
        eventoId = UUID.randomUUID();
        tenantId = "evt_congreso_2026";

        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Congreso Internacional 2026");
        evento.setSlug("congreso-internacional-2026");
        evento.setTenantId(tenantId);

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setDocumentoIdentidad("47891234");
        staff.setNombreCompleto("Operador Scanner");
        staff.setPinAcceso("$2a$10$hashedPinTest123");
        staff.setEstadoActivo(true);
        staff.setEvento(evento);

        beneficio = new BeneficioEntity();
        beneficio.setId(UUID.randomUUID());
        beneficio.setNombre("Almuerzo Buffet");
        beneficio.setOrden(1);
        beneficio.setEstado(true);

        participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Maria");
        respuestas.put("apellidos", "Alvarez");
        respuestas.put("nroDocumento", "47891234");
        participante.setRespuestasDinamicas(respuestas);
        participante.setCodigoViaje("VIAJE-777");

        org.mockito.Mockito.lenient().when(tenantRunner.runInTenant(anyString(), any(Supplier.class)))
                .thenAnswer(inv -> {
                    Supplier<?> action = inv.getArgument(1);
                    return action.get();
                });
        org.mockito.Mockito.lenient().when(tenantRunner.runInTenantContext(anyString(), any(Supplier.class)))
                .thenAnswer(inv -> {
                    Supplier<?> action = inv.getArgument(1);
                    return action.get();
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("1. Login de staff genera JWT con claim 'tenant_id' y TenantFilter enruta a evt_* sin header X-Tenant-ID")
    void testFlujoStaffLoginYEnrutamientoTenantFilter() throws Exception {
        // Arrange login
        StaffLoginRequestDTO loginRequest = new StaffLoginRequestDTO("47891234", "12345678");
        when(staffRepository.findActivosByDocumentoIdentidad("47891234")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("12345678", staff.getPinAcceso())).thenReturn(true);

        // Act 1: Login de staff
        StaffLoginResponseDTO loginResponse = staffService.login(loginRequest);

        // Assert 1: Obtención de JWT y validación de los claims obligatorios
        assertNotNull(loginResponse);
        assertNotNull(loginResponse.token());
        assertEquals("Operador Scanner", loginResponse.staff().nombreCompleto());
        assertEquals(tenantId, loginResponse.staff().evento().tenantId());

        Claims claims = jwtUtil.obtenerDatos(loginResponse.token());
        assertEquals(tenantId, claims.get("tenant_id", String.class), "El JWT debe contener el claim tenant_id");
        assertEquals(staff.getId().toString(), claims.getSubject(), "El JWT debe tener sub = staffId");
        assertEquals("STAFF_SCANNER", claims.get("rol", String.class));
        assertEquals(eventoId.toString(), claims.get("evento_id", String.class));

        // Act 2: Simulación de petición HTTP operativa del scanner sin header
        // X-Tenant-ID
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/scanner/escaneos");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + loginResponse.token());
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> tenantCapturado = new AtomicReference<>();
        MockFilterChain filterChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                tenantCapturado.set(TenantContext.getCurrentTenant());
            }
        };

        when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(tenantId), any(),
                any(), any()))
                .thenReturn(List.of(tenantId));

        jwtFilter.doFilter(request, response, (req, res) -> tenantFilter.doFilter(req, res, filterChain));

        // Assert 2: TenantFilter extrajo el tenant_id del claim del JWT y fijó el
        // TenantContext
        assertEquals(tenantId, tenantCapturado.get(),
                "TenantFilter debió fijar el TenantContext usando el claim del JWT");
    }

    @Test
    @DisplayName("2. Registro de escaneo individual y rechazo estricto de doble canje (yaEntregadoPreviamente = true)")
    void testRegistroEscaneoYRechazoDobleCanje() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "47891234",
                null,
                null);

        CustomUserDetails userDetails = new CustomUserDetails(
                staff.getId(),
                staff.getDocumentoIdentidad(),
                CustomUserDetails.TOKEN_TYPE_STAFF,
                eventoId,
                tenantId);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities()));

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(participantRepository.findByNroDocumento("47891234")).thenReturn(Optional.of(participante));

        // Paso A: Primer escaneo exitoso
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO primerEscaneo = escaneoService.registrarEscaneo(request);

        assertNotNull(primerEscaneo);
        assertFalse(primerEscaneo.yaEntregadoPreviamente(),
                "El primer escaneo no debe marcarse como entregado previamente");
        assertEquals("Maria Alvarez", primerEscaneo.participanteNombreCompleto());
        assertEquals("Almuerzo Buffet", primerEscaneo.beneficioNombre());
        assertEquals("Operador Scanner", primerEscaneo.staffNombre(),
                "El nombre del staff debe atribuirse correctamente desde CustomUserDetails/SecurityHelper");
        assertTrue(primerEscaneo.mensaje().contains("Beneficio entregado exitosamente"));
        verify(escaneoRepository, times(1)).save(any(EscaneoEntity.class));

        // Paso B: Segundo escaneo idéntico (Doble canje)
        EscaneoEntity escaneoExistente = new EscaneoEntity();
        escaneoExistente.setId(UUID.randomUUID());
        escaneoExistente.setParticipante(participante);
        escaneoExistente.setBeneficio(beneficio);
        escaneoExistente.setStaff(staff);
        escaneoExistente.setFechaEscaneo(LocalDateTime.now().minusMinutes(10));
        escaneoExistente.setEstado(true);

        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.of(escaneoExistente));

        RegistrarEscaneoResponseDTO segundoEscaneo = escaneoService.registrarEscaneo(request);

        assertNotNull(segundoEscaneo);
        assertTrue(segundoEscaneo.yaEntregadoPreviamente(),
                "El segundo escaneo DEBE marcarse como ya entregado previamente");
        assertTrue(segundoEscaneo.mensaje().contains("ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente"));
        assertEquals("Operador Scanner", segundoEscaneo.staffNombre());
        // No se debe volver a guardar
        verify(escaneoRepository, times(1)).save(any(EscaneoEntity.class));
    }

    @Test
    @DisplayName("3. Consulta de historial usa lecturas por lote sin llamadas cross-schema en memoria")
    void testConsultaHistorialEjecutaUnaSolaQuerySqlConJoin() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));

        UUID beneficioId = beneficio.getId();
        UUID participanteId = participante.getId();
        LocalDateTime fechaEscaneoEsperada = LocalDateTime.now().minusHours(2);

        // Mock de proyección nativa devuelta por la única query SQL
        HistorialEscaneoProjection mockProjection = new HistorialEscaneoProjection() {
            @Override
            public UUID getParticipanteId() {
                return participanteId;
            }

            @Override
            public String getNombres() {
                return "Maria";
            }

            @Override
            public String getApellidos() {
                return "Alvarez";
            }

            @Override
            public String getNroDocumento() {
                return "47891234";
            }

            @Override
            public String getEmail() {
                return "maria.alvarez@example.com";
            }

            @Override
            public String getCodigoViaje() {
                return "VIAJE-777";
            }

            @Override
            public String getEstadoGeneral() {
                return "CONFIRMADO";
            }

            @Override
            public UUID getBeneficioId() {
                return beneficioId;
            }

            @Override
            public String getBeneficioNombre() {
                return "Almuerzo Buffet";
            }

            @Override
            public Integer getBeneficioOrden() {
                return 1;
            }

            @Override
            public UUID getEscaneoId() {
                return UUID.randomUUID();
            }

            @Override
            public LocalDateTime getFechaEscaneo() {
                return fechaEscaneoEsperada;
            }

            @Override
            public String getStaffNombre() {
                return "Operador Scanner";
            }
        };

        participante.setEstadoGeneral(com.zendov.shared.enums.EstadoGeneralEnum.CONFIRMADO);
        EscaneoEntity escaneo = new EscaneoEntity();
        escaneo.setId(UUID.randomUUID());
        escaneo.setParticipante(participante);
        escaneo.setBeneficio(beneficio);
        escaneo.setStaff(staff);
        escaneo.setFechaEscaneo(fechaEscaneoEsperada);

        when(participantRepository.findAllActiveOrderByCreatedAtAsc()).thenReturn(List.of(participante));
        when(beneficioRepository.findByEstadoTrueOrderByOrdenAsc()).thenReturn(List.of(beneficio));
        when(escaneoRepository.findByParticipanteIdIn(any())).thenReturn(List.of(escaneo));

        // Act: Obtener historial
        List<ParticipanteHistorialDTO> historial = historialEscaneoService.obtenerHistorialEventos(eventoId);

        // Assert: los datos se cargan en lote, sin consultas por participante.
        assertNotNull(historial);
        assertEquals(1, historial.size());
        ParticipanteHistorialDTO dto = historial.get(0);
        assertEquals(participanteId, dto.id());
        assertEquals("Maria", dto.nombres());
        assertEquals("Alvarez", dto.apellidos());
        assertEquals("47891234", dto.documentoIdentidad());
        assertEquals("VIAJE-777", dto.codigoViaje());
        assertEquals(1, dto.beneficiosEstado().size());

        com.zendov.modulos.scanner.dtos.BeneficioEstadoDTO estadoBeneficio = dto.beneficiosEstado().get(0);
        assertEquals(beneficioId, estadoBeneficio.beneficioId());
        assertEquals("Almuerzo Buffet", estadoBeneficio.nombre());
        assertTrue(estadoBeneficio.entregado());
        assertEquals("Operador Scanner", estadoBeneficio.staffNombre());
        assertEquals(fechaEscaneoEsperada, estadoBeneficio.fechaEscaneo());

        // Verificaciones críticas de rendimiento y guardrails.
        verify(participantRepository, times(1)).findAllActiveOrderByCreatedAtAsc();
        verify(beneficioRepository, times(1)).findByEstadoTrueOrderByOrdenAsc();
        verify(escaneoRepository, times(1)).findByParticipanteIdIn(any());
        verify(escaneoRepository, never()).findHistorialCompleto();

        // PROHIBIDO llamadas a findAll() o joins manuales en memoria
        verify(escaneoRepository, never()).findAll();
        verify(beneficioRepository, never()).findAll();
        verify(participantRepository, never()).findAll();
    }

    @Test
    @DisplayName("4. Intento de usar JWT de evt_uno con cabecera X-Tenant-ID: evt_dos es rechazado con HTTP 403 Forbidden")
    void testRechazoIntentoCrossTenantCon403Forbidden() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", UUID.randomUUID().toString());
        claims.put("rol", "STAFF_SCANNER");
        claims.put("evento_id", UUID.randomUUID().toString());
        claims.put("tenant_id", "evt_uno");

        String tokenEvtUno = jwtUtil.generarToken("47891234", claims);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/scanner/escaneos");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + tokenEvtUno);
        request.addHeader("X-Tenant-ID", "evt_dos");
        MockHttpServletResponse response = new MockHttpServletResponse();

        MockFilterChain filterChain = new MockFilterChain();

        org.mockito.Mockito.lenient().when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq("evt_uno"), any(),
                any(), any()))
                .thenReturn(List.of("evt_uno"));
        org.mockito.Mockito.lenient().when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq("evt_dos"), any(),
                any(), any()))
                .thenReturn(List.of("evt_dos"));

        jwtFilter.doFilter(request, response, (req, res) -> tenantFilter.doFilter(req, res, filterChain));

        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus(),
                "Debe responder HTTP 403 ante discrepancia cross-tenant");
        assertTrue(response.getContentAsString().contains("Tenant inválido o no autorizado"));
        assertNull(TenantContext.getCurrentTenant(), "TenantContext no debe quedar fijado al ser rechazado");
    }
}
