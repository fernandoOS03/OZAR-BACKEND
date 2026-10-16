package com.goodNews.genesis.modulos.scanner.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.core.multitenancy.TenantRunner;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.scanner.dtos.RegistrarEscaneoRequestDTO;
import com.goodNews.genesis.modulos.scanner.dtos.RegistrarEscaneoResponseDTO;
import com.goodNews.genesis.modulos.scanner.entities.BeneficioEntity;
import com.goodNews.genesis.modulos.scanner.entities.EscaneoEntity;
import com.goodNews.genesis.modulos.scanner.entities.StaffEntity;
import com.goodNews.genesis.modulos.scanner.repositories.BeneficioRepository;
import com.goodNews.genesis.modulos.scanner.repositories.EscaneoRepository;
import com.goodNews.genesis.modulos.scanner.repositories.StaffRepository;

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
        beneficio.setEvento(evento);

        staff = new StaffEntity();
        staff.setId(UUID.randomUUID());
        staff.setDocumentoIdentidad("45892019");
        staff.setNombreCompleto("Operador 1");
        staff.setEstadoActivo(true);
        staff.setEvento(evento);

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
    @DisplayName("Debe registrar escaneo exitoso cuando el participante y beneficio son válidos")
    void registrarEscaneo_primerEscaneoExitoso() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null
        );

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(staffRepository.findByDocumentoIdentidadAndActivo("45892019")).thenReturn(Optional.of(staff));
        when(tenantRunner.runInTenantContext(eq("evt_conf_tech"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> action = inv.getArgument(1);
            return action.get();
        });
        when(participantRepository.findByNroDocumento("12345678")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.empty());

        when(escaneoRepository.save(any(EscaneoEntity.class))).thenAnswer(inv -> {
            EscaneoEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            e.setFechaEscaneo(LocalDateTime.now());
            return e;
        });

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request, "45892019");

        assertNotNull(response);
        assertFalse(response.yaEntregadoPreviamente());
        assertEquals("Carlos Gómez", response.participanteNombreCompleto());
        assertEquals("Kit de Bienvenida", response.beneficioNombre());
        assertEquals("Operador 1", response.staffNombre());
        assertTrue(response.mensaje().contains("Beneficio entregado exitosamente"));
        verify(escaneoRepository).save(any(EscaneoEntity.class));
    }

    @Test
    @DisplayName("Debe detectar escaneo duplicado y advertir que ya fue entregado previamente")
    void registrarEscaneo_duplicadoDetectado() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                null,
                "VIAJE-999",
                null
        );

        EscaneoEntity escaneoPrevio = new EscaneoEntity();
        escaneoPrevio.setId(UUID.randomUUID());
        escaneoPrevio.setParticipanteId(participante.getId());
        escaneoPrevio.setBeneficio(beneficio);
        escaneoPrevio.setStaff(staff);
        escaneoPrevio.setFechaEscaneo(LocalDateTime.now().minusHours(1));
        escaneoPrevio.setEstado(true);

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(staffRepository.findByDocumentoIdentidadAndActivo("45892019")).thenReturn(Optional.of(staff));
        when(tenantRunner.runInTenantContext(eq("evt_conf_tech"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> action = inv.getArgument(1);
            return action.get();
        });
        when(participantRepository.findByCodigoViaje("VIAJE-999")).thenReturn(Optional.of(participante));
        when(escaneoRepository.findByParticipanteIdAndBeneficioId(participante.getId(), beneficio.getId()))
                .thenReturn(Optional.of(escaneoPrevio));

        RegistrarEscaneoResponseDTO response = escaneoService.registrarEscaneo(request, "45892019");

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
                null
        );

        when(beneficioRepository.findById(beneficioInvalido)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> escaneoService.registrarEscaneo(request, "45892019"));
    }

    @Test
    @DisplayName("Debe rechazar escaneo si el beneficio está deshabilitado")
    void registrarEscaneo_beneficioDeshabilitado() {
        beneficio.setEstado(false);
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "12345678",
                null,
                null
        );

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));

        assertThrows(BadRequestException.class, () -> escaneoService.registrarEscaneo(request, "45892019"));
    }

    @Test
    @DisplayName("Debe lanzar ResourceNotFoundException si ningún criterio encuentra al participante")
    void registrarEscaneo_participanteNoEncontrado() {
        RegistrarEscaneoRequestDTO request = new RegistrarEscaneoRequestDTO(
                beneficio.getId(),
                "00000000",
                null,
                null
        );

        when(beneficioRepository.findById(beneficio.getId())).thenReturn(Optional.of(beneficio));
        when(staffRepository.findByDocumentoIdentidadAndActivo("45892019")).thenReturn(Optional.of(staff));
        when(tenantRunner.runInTenantContext(eq("evt_conf_tech"), any(Supplier.class))).thenAnswer(inv -> {
            Supplier<?> action = inv.getArgument(1);
            return action.get();
        });
        when(participantRepository.findByNroDocumento("00000000")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> escaneoService.registrarEscaneo(request, "45892019"));
    }
}
