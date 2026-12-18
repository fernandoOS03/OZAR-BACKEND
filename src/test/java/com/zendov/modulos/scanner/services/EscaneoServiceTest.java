package com.zendov.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.CustomUserDetails;
import com.zendov.core.security.SecurityHelper;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.zendov.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.zendov.modulos.scanner.entities.BeneficioEntity;
import com.zendov.modulos.scanner.entities.EscaneoEntity;
import com.zendov.modulos.scanner.entities.StaffEntity;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import com.zendov.modulos.scanner.repositories.StaffRepository;

@ExtendWith(MockitoExtension.class)
class EscaneoServiceTest {

    @Mock
    private BeneficioRepository beneficioRepository;

    @Mock
    private EscaneoRepository escaneoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private StaffRepository staffRepository;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private SecurityHelper securityHelper;

    @InjectMocks
    private EscaneoService escaneoService;

    private UUID eventoId;
    private EventoEntity evento;
    private BeneficioEntity beneficio;
    private StaffEntity staff;
    private ParticipantsEntity participante;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setNombre("Conferencia Tech");
        evento.setTenantId("evt_conf_tech");

        beneficio = new BeneficioEntity();
        beneficio.setId(UUID.randomUUID());
        beneficio.setNombre("Kit de Bienvenida");
        beneficio.setEstado(true);
        beneficio.setOrden(1);

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setDocumentoIdentidad("45892019");
        staff.setNombreCompleto("Operador 1");
        staff.setEstadoActivo(true);

        participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Carlos");
        respuestas.put("apellidos", "Gómez");
        respuestas.put("nroDocumento", "12345678");
        participante.setRespuestasDinamicas(respuestas);
        participante.setCodigoViaje("VIAJE-999");
    }

    @Test
    @DisplayName("Debe registrar escaneo exitoso cuando el participante y beneficio son válidos con staff autenticado vía SecurityHelper")
    void registrarEscaneo_primerEscaneoExitoso() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null);

        CustomUserDetails cud = new CustomUserDetails(staff.getId(), "45892019", CustomUserDetails.TOKEN_TYPE_STAFF);
        when(securityHelper.getCurrentUser()).thenReturn(cud);
        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByNroDocumento("12345678")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request);

        assertNotNull(response);
        assertFalse(response.yaEntregadoPreviamente());
        assertEquals("Carlos Gómez", response.participanteNombreCompleto());
        assertEquals("Kit de Bienvenida", response.beneficioNombre());
        assertEquals("Operador 1", response.staffNombre());
        assertTrue(response.mensaje().contains("Beneficio entregado exitosamente"));
        verify(escaneoRepository).save(any(EscaneoEntity.class));
    }

    @Test
    @DisplayName("Debe registrar escaneo exitoso cuando se proporciona staffId explícito por UUID")
    void registrarEscaneo_conStaffIdExplicito() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null);

        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByNroDocumento("12345678")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request, staff.getId());

        assertNotNull(response);
        assertFalse(response.yaEntregadoPreviamente());
        assertEquals("Operador 1", response.staffNombre());
    }

    @Test
    @DisplayName("Debe registrar escaneo sin staff cuando el usuario autenticado no es staff (ej. SCOPE_USER)")
    void registrarEscaneo_cuandoUsuarioNoEsStaff() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null);

        CustomUserDetails cud = new CustomUserDetails(UUID.randomUUID(), "admin@test.com", CustomUserDetails.TOKEN_TYPE_USER);
        when(securityHelper.getCurrentUser()).thenReturn(cud);
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByNroDocumento("12345678")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request);

        assertNotNull(response);
        assertNull(response.staffNombre());
    }

    @Test
    @DisplayName("Debe registrar escaneo con staff null cuando no hay sesión autenticada en contexto")
    void registrarEscaneo_sinSesion() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null);

        when(securityHelper.getCurrentUser()).thenThrow(new AuthenticationCredentialsNotFoundException("No session"));
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByNroDocumento("12345678")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request);

        assertNotNull(response);
        assertNull(response.staffNombre());
    }

    @Test
    @DisplayName("Debe detectar escaneo duplicado y advertir que ya fue entregado previamente")
    void registrarEscaneo_duplicadoDetectado() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                null,
                "VIAJE-999",
                null);

        EscaneoEntity escaneoPrevio = new EscaneoEntity();
        escaneoPrevio.setId(UUID.randomUUID());
        escaneoPrevio.setParticipante(participante);
        escaneoPrevio.setBeneficio(beneficio);
        escaneoPrevio.setStaff(staff);
        escaneoPrevio.setFechaEscaneo(LocalDateTime.now().minusHours(1));
        escaneoPrevio.setEstado(true);

        CustomUserDetails cud = new CustomUserDetails(staff.getId(), "45892019", CustomUserDetails.TOKEN_TYPE_STAFF);
        when(securityHelper.getCurrentUser()).thenReturn(cud);
        when(staffRepository.findById(staff.getId())).thenReturn(Optional.of(staff));
        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByCodigoViaje("VIAJE-999")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.of(escaneoPrevio));

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request);

        assertNotNull(response);
        assertTrue(response.yaEntregadoPreviamente());
        assertTrue(response.mensaje().contains("ATENCIÓN: Este beneficio YA FUE ENTREGADO previamente"));
        assertEquals("Operador 1", response.staffNombre());
    }

    @Test
    @DisplayName("Debe lanzar ResourceNotFoundException si el beneficio no existe")
    void registrarEscaneo_beneficioNoExiste() {
        UUID beneficioInvalido = UUID.randomUUID();
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficioInvalido,
                "12345678",
                null,
                null);

        when(beneficioRepository.findById(beneficioInvalido)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> escaneoService.registrarEscaneo(request));
    }

    @Test
    @DisplayName("Debe rechazar escaneo si el beneficio está deshabilitado")
    void registrarEscaneo_beneficioDeshabilitado() {
        beneficio.setEstado(false);
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null);

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));

        assertThrows(BadRequestException.class, () -> escaneoService.registrarEscaneo(request));
    }

    @Test
    @DisplayName("Debe lanzar ResourceNotFoundException si ningún criterio encuentra al participante")
    void registrarEscaneo_participanteNoEncontrado() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "00000000",
                null,
                null);

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(participantRepository.findByNroDocumento("00000000")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> escaneoService.registrarEscaneo(request));
    }
}
