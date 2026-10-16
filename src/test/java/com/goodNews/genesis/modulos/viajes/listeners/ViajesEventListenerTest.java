package com.goodNews.genesis.modulos.viajes.listeners;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.goodNews.genesis.modulos.participantes.dtos.ViajeRegistroDTO;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.viajes.entities.TravelInformationEntity;
import com.goodNews.genesis.modulos.viajes.repositories.TravelInformationRepository;
import com.goodNews.genesis.modulos.viajes.services.ViajeService;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;
import com.goodNews.genesis.shared.enums.MedTransporteEnum;
import com.goodNews.genesis.shared.enums.ModuloEnum;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class ViajesEventListenerTest {

    @Mock
    private TravelInformationRepository travelInformationRepository;
    @Mock
    private ViajeService viajeService;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private EventModuleCapabilityService moduleCapabilityService;

    @InjectMocks
    private ViajesEventListener listener;

    private UUID eventoId;
    private UUID participanteId;
    private EventoEntity evento;
    private ParticipantsEntity participante;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        participanteId = UUID.randomUUID();

        evento = new EventoEntity();
        evento.setId(eventoId);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
    }

    @Test
    void cuandoModuloViajesEstaDeshabilitado_marcaEstadoTransporteNoAplica() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)).thenReturn(false);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        assertEquals(EstadoTransporteEnum.NO_APLICA, participante.getEstadoTransporte());
        verify(participantRepository).save(participante);
        verify(travelInformationRepository, never()).save(any());
    }

    @Test
    void cuandoModuloViajesEstaHabilitadoSinDatosViaje_generaCodigoYGuardaEntidadPendiente() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(travelInformationRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());

        ParticipanteRegistroDTO dto = new ParticipanteRegistroDTO(java.util.Map.of(), null, false);
        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, dto, eventoId);

        listener.onParticipanteRegistrado(event);

        assertNotNull(participante.getCodigoViaje());
        assertEquals(5, participante.getCodigoViaje().length());
        assertEquals(EstadoTransporteEnum.PENDIENTE, participante.getEstadoTransporte());

        verify(travelInformationRepository).save(any(TravelInformationEntity.class));
        verify(participantRepository).save(participante);
    }

    @Test
    void cuandoModuloViajesEstaHabilitadoConDatosViaje_asignaTransporte() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(travelInformationRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());

        ViajeRegistroDTO viajeDto = new ViajeRegistroDTO(
                true,
                MedTransporteEnum.AEREO,
                "LATAM",
                "LA123",
                null,
                null,
                null,
                "Aeropuerto Jorge Chavez"
        );
        ParticipanteRegistroDTO dto = new ParticipanteRegistroDTO(java.util.Map.of(), viajeDto, false);
        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, dto, eventoId);

        listener.onParticipanteRegistrado(event);

        assertNotNull(participante.getCodigoViaje());
        assertEquals(EstadoTransporteEnum.ASIGNADO, participante.getEstadoTransporte());

        ArgumentCaptor<TravelInformationEntity> captor = ArgumentCaptor.forClass(TravelInformationEntity.class);
        verify(travelInformationRepository).save(captor.capture());
        TravelInformationEntity infoGuardada = captor.getValue();
        assertEquals(MedTransporteEnum.AEREO, infoGuardada.getTipoTransporte());
        assertEquals("LATAM", infoGuardada.getEmpresaTransporte());
        assertEquals("LA123", infoGuardada.getNroVuelo());
        assertEquals("Aeropuerto Jorge Chavez", infoGuardada.getLugarLlegada());
    }
}
