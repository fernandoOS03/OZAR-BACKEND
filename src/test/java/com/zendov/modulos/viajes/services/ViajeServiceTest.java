package com.zendov.modulos.viajes.services;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.zendov.shared.enums.EstadoTransporteEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ViajeServiceTest {

    @Mock
    private TravelInformationRepository travelInformationRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private ValidadorTransporteStrategy validadorTransporteStrategy;

    @Spy
    private List<ValidadorTransporteStrategy> validadoresTransporte = new ArrayList<>();

    @InjectMocks
    private ViajeService viajeService;

    @BeforeEach
    void setUp() {
        validadoresTransporte.add(validadorTransporteStrategy);
    }

    @Test
    @DisplayName("Verificación exitosa con código de viaje y documento")
    void testVerificarCodigoViaje_Exitoso() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
        participant.setCodigoViaje("VIAJE123");
        participant.getRespuestasDinamicas().put("nroDocumento", "12345678");
        participant.getRespuestasDinamicas().put("nombres", "Fernando");
        participant.getRespuestasDinamicas().put("nroDocumento", "12345678");
        participant.setCodigoViaje("VIAJE123");

        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "VIAJE-123"))
                .thenReturn(Optional.of(participant));

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "VIAJE-123");
        VerificacionResponseDTO response = viajeService.verificarCodigoViaje(dto);

        assertNotNull(response);
        assertEquals(partId, response.participanteId());
        assertEquals("Juan", response.nombres());
    }

    @Test
    @DisplayName("Verificación falla si no coincide el documento")
    void testVerificarCodigoViaje_DocumentoInvalido() {
        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "VIAJE-123"))
                .thenReturn(Optional.empty());

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "VIAJE-123");
        assertThrows(BadRequestException.class, () -> viajeService.verificarCodigoViaje(dto));
    }

    @Test
    @DisplayName("Actualizar viaje para participante existente")
    void testActualizarViaje_Exitoso() {
        when(validadorTransporteStrategy.aplicarPara(MedTransporteEnum.AEREO)).thenReturn(true);
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
        participant.setCodigoViaje("VIAJE-123");
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Juan");
        respuestas.put("nroDocumento", "12345678");
        participant.setRespuestasDinamicas(respuestas);

        when(participantRepository.findById(partId)).thenReturn(Optional.of(participant));
        when(travelInformationRepository.findByParticipanteId(partId)).thenReturn(Optional.empty());

        TravelInformationEntity savedEntity = new TravelInformationEntity();
        savedEntity.setId(UUID.randomUUID());
        savedEntity.setTipoTransporte(MedTransporteEnum.AEREO);
        savedEntity.setEmpresaTransporte("Latam");
        savedEntity.setNroVuelo("LA123");

        when(travelInformationRepository.save(any(TravelInformationEntity.class))).thenReturn(savedEntity);

        ActualizarViajeDTO request = new ActualizarViajeDTO(
                "12345678",
                "VIAJE123",
                MedTransporteEnum.AEREO,
                "Latam",
                "LA123",
                LocalDateTime.now().plusDays(1),
                LocalDateTime.now().plusDays(5),
                "https://res.cloudinary.com/test/boleto.pdf",
                "Lima");

        ActualizarViajeDTO result = viajeService.actualizarViajeParticipante(request, partId);

        assertNotNull(result);
        assertEquals(MedTransporteEnum.AEREO, result.tipoTransporte());
        assertEquals("Latam", result.empresaTransporte());
        verify(participantRepository).save(participant);
        assertEquals(EstadoTransporteEnum.ASIGNADO, participant.getEstadoTransporte());
    }
}
