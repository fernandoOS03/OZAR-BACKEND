package com.goodNews.genesis.modulos.viajes.services;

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

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.viajes.dtos.ActualizarViajeDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificacionResponseDTO;
import com.goodNews.genesis.modulos.viajes.dtos.VerificarViajeDTO;
import com.goodNews.genesis.modulos.viajes.entities.TravelInformationEntity;
import com.goodNews.genesis.modulos.viajes.repositories.TravelInformationRepository;
import com.goodNews.genesis.modulos.viajes.strategies.ValidadorTransporteStrategy;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;
import com.goodNews.genesis.shared.enums.MedTransporteEnum;
import com.goodNews.genesis.shared.events.CorreoDisparadorEvent;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;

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
                applicationEventPublisher
        );
    }

    @Test
    @DisplayName("Verificar código de viaje exitoso")
    void testVerificarCodigoViaje_Exitoso() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participant = new ParticipantsEntity();
        participant.setId(partId);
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
                null,
                MedTransporteEnum.AEREO,
                "Latam",
                "LA123",
                "Lima",
                LocalDateTime.now().plusDays(1),
                LocalDateTime.now().plusDays(5),
                "http://boleto.pdf"
        );

        ActualizarViajeDTO result = viajeService.actualizarViajeParticipante(request, partId);

        assertNotNull(result);
        assertEquals(MedTransporteEnum.AEREO, result.tipoTransporte());
        assertEquals("Latam", result.empresaTransporte());
        verify(participantRepository).save(participant);
        assertEquals(EstadoTransporteEnum.ASIGNADO, participant.getEstadoTransporte());
    }
}
