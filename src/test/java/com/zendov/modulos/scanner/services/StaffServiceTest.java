package com.zendov.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ModuleDisabledException;
import com.zendov.core.exceptions.RateLimitExceededException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.RateLimitingService;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.core.security.jwt.UserSessionService;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.modulos.scanner.dtos.StaffResponseDTO;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.StaffRepository;

@ExtendWith(MockitoExtension.class)
class StaffServiceTest {

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private RateLimitingService rateLimitingService;

    @Mock
    private EventModuleCapabilityService eventModuleCapabilityService;

    @Mock
    private UserSessionService userSessionService;

    @InjectMocks
    private StaffService staffService;

    @Captor
    private ArgumentCaptor<Map<String, Object>> claimsCaptor;

    private UUID eventoId;
    private EventoEntity evento;
    private StaffEntity staff;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Conferencia Anual");
        evento.setSlug("conferencia-anual");
        evento.setTenantId("evt_conf_anual");
        evento.setActivo(true);

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setDocumentoIdentidad("72819201");
        staff.setNombreCompleto("Operador Puerta");
        staff.setPinAcceso("encodedPin123");
        staff.setEstadoActivo(true);
        staff.setEvento(evento);
    }

    @Test
    @DisplayName("Debe registrar un nuevo staff en el esquema del tenant y generar PIN de 8 dígitos (M-10)")
    void crearStaff_exitoso() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.existsByDocumentoIdentidadAndEventoId("72819201", eventoId)).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("encodedPin123");
        when(staffRepository.save(any(StaffEntity.class))).thenAnswer(invocation -> {
            StaffEntity s = invocation.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        CrearStaffResponseDTO response = staffService.crearStaff(eventoId, request);

        assertNotNull(response);
        assertEquals("72819201", response.documentoIdentidad());
        assertEquals("Operador Puerta", response.nombreCompleto());
        assertNotNull(response.pinGenerado());
        assertEquals(8, response.pinGenerado().length(), "El PIN generado debe tener 8 dígitos numéricos");
        verify(staffRepository).save(any(StaffEntity.class));
    }

    @Test
    @DisplayName("Debe lanzar ResourceNotFoundException si el evento no existe al crear staff")
    void crearStaff_eventoNoExiste() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> staffService.crearStaff(eventoId, request));
    }

    @Test
    @DisplayName("Debe rechazar staff con documento duplicado en el mismo tenant")
    void crearStaff_documentoDuplicado() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.existsByDocumentoIdentidadAndEventoId("72819201", eventoId)).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.crearStaff(eventoId, request));
    }

    @Test
    @DisplayName("Login exitoso con Documento y PIN: autentica, aplica tres cubos y genera JWT con tenant_id y sub")
    void login_exitosoConDocumentoYPin() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "12345678");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("12345678", "encodedPin123")).thenReturn(true);
        when(eventModuleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CHECKIN)).thenReturn(true);
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(jwtUtil.generarToken(eq(staff.getId().toString()), claimsCaptor.capture())).thenReturn("jwt.token.valido");

        StaffLoginResponseDTO response = staffService.login(request, "192.168.1.100");

        assertNotNull(response);
        assertEquals("jwt.token.valido", response.token());
        assertEquals("72819201", response.staff().documentoIdentidad());
        assertEquals("Operador Puerta", response.staff().nombreCompleto());
        assertEquals("evt_conf_anual", response.staff().evento().tenantId());

        // Verificar 3 cubos independientes de rate limit (M-10)
        verify(rateLimitingService, times(1)).checkAllowed("scanner:ip:192.168.1.100", 20);
        verify(rateLimitingService, times(1)).checkAllowed(org.mockito.ArgumentMatchers.startsWith("scanner:doc:"), eq(5));
        verify(rateLimitingService, times(1)).checkAllowed("scanner:global", 300);
        // Reset ante login exitoso
        verify(rateLimitingService, times(1)).reset(org.mockito.ArgumentMatchers.startsWith("scanner:doc:"));

        Map<String, Object> claims = claimsCaptor.getValue();
        assertEquals(staff.getId().toString(), claims.get("sub"));
        assertEquals("STAFF", claims.get("token_type"));
        assertEquals(eventoId.toString(), claims.get("evento_id"));
        assertEquals("evt_conf_anual", claims.get("tenant_id"));
        assertEquals(1, claims.get("sv"));
    }

    @Test
    @DisplayName("M-10: Login interrumpido si excede rate limit por documento (protege contra rotación de IPs)")
    void login_rateLimitExcedidoPorDocumento() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "12345678");

        org.mockito.Mockito.doNothing().when(rateLimitingService).checkAllowed(org.mockito.ArgumentMatchers.startsWith("scanner:ip:"), eq(20));
        doThrow(new RateLimitExceededException("Demasiados intentos", 60))
                .when(rateLimitingService).checkAllowed(org.mockito.ArgumentMatchers.startsWith("scanner:doc:"), eq(5));

        assertThrows(RateLimitExceededException.class, () -> staffService.login(request, "203.0.113.1"));
        verify(staffRepository, never()).findActivosByDocumentoIdentidad(anyString());
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    @DisplayName("Debe fallar login si el evento asignado está inactivo")
    void login_eventoInactivo() {
        evento.setActivo(false);
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "12345678");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("12345678", "encodedPin123")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el staff no existe o está inactivo")
    void login_staffNoExiste() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("99999999", "12345678");

        when(staffRepository.findActivosByDocumentoIdentidad("99999999")).thenReturn(List.of());
        when(staffRepository.findByDocumentoIdentidadAndActivo("99999999")).thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class, () -> staffService.login(request));
        verify(passwordEncoder).matches(eq("12345678"), eq(StaffService.DUMMY_HASH));
        verify(rateLimitingService, never()).reset(anyString());
    }

    @Test
    @DisplayName("Debe fallar login si el PIN no coincide con el hash")
    void login_pinInvalido() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "00000000");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("00000000", "encodedPin123")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () -> staffService.login(request));
        verify(rateLimitingService, never()).reset(anyString());
    }

    @Test
    @DisplayName("Debe listar staff asignado al evento ocultando el hash del PIN")
    void listarStaffPorEvento_exitoso() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findByEventoId(eventoId)).thenReturn(List.of(staff));

        List<StaffResponseDTO> resultado = staffService.listarStaffPorEvento(eventoId);

        assertNotNull(resultado);
        assertEquals(1, resultado.size());
        assertEquals("Operador Puerta", resultado.get(0).nombreCompleto());
    }

    @Test
    @DisplayName("Debe rechazar login de staff con ModuleDisabledException cuando CHECKIN está desactivado")
    void login_moduloCheckinDeshabilitado() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "12345678");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("12345678", "encodedPin123")).thenReturn(true);
        when(eventModuleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.CHECKIN)).thenReturn(false);

        assertThrows(ModuleDisabledException.class, () -> staffService.login(request, "192.168.1.100"));
        verify(jwtUtil, never()).generarToken(anyString(), any());
    }

    @Test
    @DisplayName("P-07: regenerarPin incrementa tokenVersion e invalida caché de sesión del staff")
    void regenerarPin_incrementaTokenVersionEInvalidaSesion() {
        staff.setTokenVersion(1);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(passwordEncoder.encode(anyString())).thenReturn("newEncodedPin");
        when(staffRepository.save(any(StaffEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CrearStaffResponseDTO response = staffService.regenerarPin(eventoId, staff.getId());

        assertNotNull(response.pinGenerado());
        assertEquals(2, staff.getTokenVersion());
        verify(userSessionService).invalidateStaff(staff.getId());
    }

    @Test
    @DisplayName("P-07: cambiarEstado incrementa tokenVersion e invalida caché de sesión del staff")
    void cambiarEstado_incrementaTokenVersionEInvalidaSesion() {
        staff.setTokenVersion(2);
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(staffRepository.save(any(StaffEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        StaffResponseDTO response = staffService.cambiarEstado(eventoId, staff.getId(), false);

        assertEquals(false, response.estadoActivo());
        assertEquals(3, staff.getTokenVersion());
        verify(userSessionService).invalidateStaff(staff.getId());
    }
}