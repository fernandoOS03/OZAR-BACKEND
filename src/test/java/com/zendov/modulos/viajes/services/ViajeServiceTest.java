package com.zendov.modulos.viajes.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.viajes.dtos.ActualizarViajeDTO;
import com.zendov.modulos.viajes.dtos.VerificacionResponseDTO;
import com.zendov.modulos.viajes.dtos.VerificarViajeDTO;
import com.zendov.modulos.viajes.entities.TravelInformationEntity;
import com.zendov.modulos.viajes.repositories.TravelInformationRepository;
import com.zendov.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class ViajeServiceTest {

    @Mock
    private TravelInformationRepository travelInformationRepository;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private ValidadorTransporteStrategy validadorTransporteStrategy;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private ViajeService viajeService;

    @BeforeEach
    void setUp() {
        viajeService = new ViajeService(
                travelInformationRepository,
                participantRepository,
                eventoRepository,
                List.of(validadorTransporteStrategy),
                participantStateContextService,
                applicationEventPublisher);
    }

    @Test
    @DisplayName("Verificar código de viaje exitoso")
    void testVerificarCodigoViaje_Exitoso() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
        participant.setCodigoViaje("VIAJE123");
        participant.getRespuestasDinamicas().put("nroDocumento", "12345678");
        participant.getRespuestasDinamicas().put("nombres", "Fernando");
        participant.getRespuestasDinamicas().put("nroDocumento", "12345678");
        participant.setCodigoViaje("VIAJE123");

        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "VIAJE123"))
                .thenReturn(Optional.of(participant));

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "viaje123");
        VerificacionResponseDTO response = viajeService.verificarCodigoViaje(dto);

        assertNotNull(response);
        assertEquals(partId, response.participanteId());
        assertEquals("Fernando", response.nombres());
    }

    @Test
    @DisplayName("Verificar código de viaje fallido lanza BadRequestException")
    void testVerificarCodigoViaje_NoEncontrado() {
        when(participantRepository.findByNroDocumentoAndCodigoViaje("12345678", "CODIGO"))
                .thenReturn(Optional.empty());

        VerificarViajeDTO dto = new VerificarViajeDTO("12345678", "codigo");
        assertThrows(BadRequestException.class, () -> viajeService.verificarCodigoViaje(dto));
    }

    @Test
    @DisplayName("Actualizar viaje para participante existente")
    void testActualizarViaje_Exitoso() {
        when(validadorTransporteStrategy.aplicarPara(MedTransporteEnum.AEREO)).thenReturn(true);
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);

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
