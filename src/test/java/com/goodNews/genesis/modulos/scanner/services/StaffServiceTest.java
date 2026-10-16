package com.goodNews.genesis.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.security.jwt.JwtUtil;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.scanner.dtos.CrearStaffRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.CrearStaffResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffLoginRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffLoginResponseDTO;
import com.goodNews.genesis.modulos.scanner.dtos.StaffResponseDTO;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;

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

    @InjectMocks
    private StaffService staffService;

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

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setDocumentoIdentidad("72819201");
        staff.setNombreCompleto("Operador Puerta");
        staff.setPinAcceso("encodedPin123");
        staff.setEstadoActivo(true);
        staff.setEvento(evento);
    }

    @Test
    @DisplayName("Debe registrar un nuevo staff y generar un PIN de 6 dígitos")
    void crearStaff_exitoso() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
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
    @DisplayName("Debe rechazar staff con documento duplicado en el mismo evento")
    void crearStaff_documentoDuplicado() {
        CrearStaffRequestDTO request = new CrearStaffRequestDTO("72819201", "Operador Puerta");
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(staffRepository.existsByDocumentoIdentidadAndEventoId("72819201", eventoId)).thenReturn(true);

        assertThrows(BadRequestException.class, () -> staffService.crearStaff(eventoId, request));
    }

    @Test
    @DisplayName("Debe autenticar staff con DNI y PIN correcto y generar JWT con claims de scanner")
    void login_exitoso() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "123456");

        when(staffRepository.findByDocumentoIdentidadAndActivo("72819201")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("123456", "encodedPin123")).thenReturn(true);
        when(jwtUtil.generarToken(eq("72819201"), anyMap())).thenReturn("fake.jwt.token");

        StaffLoginResponseDTO response = staffService.login(request);

        assertNotNull(response);
        assertEquals("fake.jwt.token", response.token());
        assertEquals("72819201", response.staff().documentoIdentidad());
        assertEquals("Operador Puerta", response.staff().nombreCompleto());
        assertEquals("evt_conf_anual", response.staff().evento().tenantId());
    }

    @Test
    @DisplayName("Debe fallar login si el staff no existe o está inactivo")
    void login_staffNoExiste() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("99999999", "123456");
        when(staffRepository.findByDocumentoIdentidadAndActivo("99999999")).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe fallar login si el PIN no coincide con el hash")
    void login_pinInvalido() {
        StaffLoginRequestDTO request = new StaffLoginRequestDTO("72819201", "000000");

        when(staffRepository.findByDocumentoIdentidadAndActivo("72819201")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("000000", "encodedPin123")).thenReturn(false);

        assertThrows(BadRequestException.class, () -> staffService.login(request));
    }

    @Test
    @DisplayName("Debe listar staff asignado al evento ocultando el hash del PIN")
    void listarStaffPorEvento_exitoso() {
        when(eventoRepository.existsById(eventoId)).thenReturn(true);
        when(staffRepository.findByEventoId(eventoId)).thenReturn(List.of(staff));

        List<StaffResponseDTO> resultado = staffService.listarStaffPorEvento(eventoId);

        assertNotNull(resultado);
        assertEquals(1, resultado.size());
        assertEquals("******", resultado.get(0).pinPlano());
        assertEquals("Operador Puerta", resultado.get(0).nombreCompleto());
    }
}
