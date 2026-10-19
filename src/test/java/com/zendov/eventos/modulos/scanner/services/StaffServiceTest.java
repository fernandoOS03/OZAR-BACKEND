package com.zendov.eventos.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.security.crypto.password.PasswordEncoder;

import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.core.multitenancy.TenantRunner;
import com.zendov.eventos.core.security.jwt.JwtUtil;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.zendov.eventos.modulos.scanner.dtos.StaffResponseDTO;
import com.zendov.eventos.modulos.scanner.entities.StaffEntity;
import com.zendov.eventos.modulos.scanner.repositories.StaffRepository;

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
    }

    @Test
    @DisplayName("Debe registrar un nuevo staff en el esquema del tenant y generar PIN")
    void crearStaff_exitoso() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.existsByDocumentoIdentidad("72819201")).thenReturn(false);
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
        assertEquals(6, response.pinGenerado().length());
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
        when(staffRepository.existsByDocumentoIdentidad("72819201")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.crearStaff(eventoId, request));
    }

    @Test
    @DisplayName("Login exitoso con eventoSlug: autentica en tenant y genera JWT con tenant_id, sub y STAFF_SCANNER")
    void login_exitosoConSlug() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456", "conferencia-anual", null);

        when(eventoRepository.findByTenantIdAndActivoTrue("conferencia-anual")).thenReturn(Optional.empty());
        when(eventoRepository.findBySlugAndActivoTrue("conferencia-anual")).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findByDocumentoIdentidadAndActivo("72819201")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("123456", "encodedPin123")).thenReturn(true);
        when(jwtUtil.generarToken(eq(staff.getId().toString()), claimsCaptor.capture())).thenReturn("jwt.token.valido");

        StaffLoginResponseDTO response = staffService.login(request);

        assertNotNull(response);
        assertEquals("jwt.token.valido", response.token());
        assertEquals("72819201", response.staff().documentoIdentidad());
        assertEquals("Operador Puerta", response.staff().nombreCompleto());
        assertEquals("evt_conf_anual", response.staff().evento().tenantId());

        Map<String, Object> claims = claimsCaptor.getValue();
        assertEquals(staff.getId().toString(), claims.get("sub"));
        assertEquals("STAFF_SCANNER", claims.get("rol"));
        assertEquals(eventoId.toString(), claims.get("evento_id"));
        assertEquals("evt_conf_anual", claims.get("tenant_id"));
    }

    @Test
    @DisplayName("Login exitoso enviando cabecera X-Tenant-ID")
    void login_exitosoConCabeceraTenantId() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456");
        String tenantHeader = "evt_conf_anual";

        when(eventoRepository.findByTenantIdAndActivoTrue("evt_conf_anual")).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findByDocumentoIdentidadAndActivo("72819201")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("123456", "encodedPin123")).thenReturn(true);
        when(jwtUtil.generarToken(eq(staff.getId().toString()), claimsCaptor.capture())).thenReturn("jwt.token.header");

        StaffLoginResponseDTO response = staffService.login(request, tenantHeader);

        assertNotNull(response);
        assertEquals("jwt.token.header", response.token());
        assertEquals("evt_conf_anual", claimsCaptor.getValue().get("tenant_id"));
    }

    @Test
    @DisplayName("Debe fallar login si no se especifica ni slug ni tenantId ni header")
    void login_sinIdentificadorEvento() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456", null, null);

        assertThrows(BadRequestException.class, () -> staffService.login(request, null));
    }

    @Test
    @DisplayName("Debe fallar login si el evento no existe o no esta activo")
    void login_eventoInactivo() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456", "evento-inactivo", null);

        when(eventoRepository.findByTenantIdAndActivoTrue("evento-inactivo")).thenReturn(Optional.empty());
        when(eventoRepository.findBySlugAndActivoTrue("evento-inactivo")).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el staff no existe o está inactivo en el tenant")
    void login_staffNoExiste() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("99999999", "123456", "conferencia-anual", null);

        when(eventoRepository.findByTenantIdAndActivoTrue("conferencia-anual")).thenReturn(Optional.empty());
        when(eventoRepository.findBySlugAndActivoTrue("conferencia-anual")).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findByDocumentoIdentidadAndActivo("99999999")).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el PIN no coincide con el hash")
    void login_pinInvalido() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "000000", "conferencia-anual", null);

        when(eventoRepository.findByTenantIdAndActivoTrue("conferencia-anual")).thenReturn(Optional.empty());
        when(eventoRepository.findBySlugAndActivoTrue("conferencia-anual")).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findByDocumentoIdentidadAndActivo("72819201")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("000000", "encodedPin123")).thenReturn(false);

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe listar staff asignado al tenant ocultando el hash del PIN")
    void listarStaffPorEvento_exitoso() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(staffRepository.findAllByOrderByNombreCompletoAsc()).thenReturn(List.of(staff));

        List<StaffResponseDTO> resultado = staffService.listarStaffPorEvento(eventoId);

        assertNotNull(resultado);
        assertEquals(1, resultado.size());
        assertEquals("******", resultado.get(0).pinPlano());
        assertEquals("Operador Puerta", resultado.get(0).nombreCompleto());
    }
}
