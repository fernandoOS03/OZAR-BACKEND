package com.zendov.modulos.scanner.services;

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

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.jwt.JwtUtil;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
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
    @DisplayName("Debe registrar un nuevo staff en el esquema del tenant y generar PIN")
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
        when(staffRepository.existsByDocumentoIdentidadAndEventoId("72819201", eventoId)).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.crearStaff(eventoId, request));
    }

    @Test
    @DisplayName("Login exitoso con Documento y PIN: autentica y genera JWT con tenant_id y sub")
    void login_exitosoConDocumentoYPin() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("123456", "encodedPin123")).thenReturn(true);
        when(tenantRunner.runInTenant(eq("evt_conf_anual"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> supplier = inv.getArgument(1);
            return supplier.get();
        });
        when(jwtUtil.generarToken(eq(staff.getId().toString()), claimsCaptor.capture())).thenReturn("jwt.token.valido");

        StaffLoginResponseDTO response = staffService.login(request);

        assertNotNull(response);
        assertEquals("jwt.token.valido", response.token());
        assertEquals("72819201", response.staff().documentoIdentidad());
        assertEquals("Operador Puerta", response.staff().nombreCompleto());
        assertEquals("evt_conf_anual", response.staff().evento().tenantId());

        Map<String, Object> claims = claimsCaptor.getValue();
        assertEquals(staff.getId().toString(), claims.get("sub"));
        assertEquals("STAFF", claims.get("token_type"));
        assertEquals(eventoId.toString(), claims.get("evento_id"));
        assertEquals("evt_conf_anual", claims.get("tenant_id"));
    }

    @Test
    @DisplayName("Debe fallar login si el evento asignado está inactivo")
    void login_eventoInactivo() {
        evento.setActivo(false);
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("123456", "encodedPin123")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el staff no existe o está inactivo")
    void login_staffNoExiste() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("99999999", "123456");

        when(staffRepository.findActivosByDocumentoIdentidad("99999999")).thenReturn(List.of());
        when(staffRepository.findByDocumentoIdentidadAndActivo("99999999")).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el PIN no coincide con el hash")
    void login_pinInvalido() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "000000");

        when(staffRepository.findActivosByDocumentoIdentidad("72819201")).thenReturn(List.of(staff));
        when(passwordEncoder.matches("000000", "encodedPin123")).thenReturn(false);

        assertThrows(BadRequestException.class, () -> staffService.login(request));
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
}
