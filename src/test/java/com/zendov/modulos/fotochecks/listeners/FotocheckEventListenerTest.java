package com.zendov.modulos.fotochecks.listeners;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FotocheckEventListenerTest {

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private EventModuleCapabilityService moduleCapabilityService;

    @InjectMocks
    private FotocheckEventListener fotocheckEventListener;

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
    @DisplayName("Genera código de acreditación si módulo FOTOCHECKS está activo y participante no tiene código")
    void testGeneraCodigoAcreditacionCuandoFotochecksActivo() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.FOTOCHECKS)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        fotocheckEventListener.onParticipanteRegistrado(event);

        assertNotNull(participante.getCodigoViaje(), "Debe haberse generado el código de acreditación");
        verify(participantStateContextService).recalcularEstado(participante, evento);
        verify(participantRepository).save(participante);
    }

    @Test
    @DisplayName("No realiza acciones si módulo FOTOCHECKS está deshabilitado")
    void testNoHaceNadaSiFotochecksInactivo() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.FOTOCHECKS)).thenReturn(false);

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        fotocheckEventListener.onParticipanteRegistrado(event);

        assertNull(participante.getCodigoViaje());
        verify(participantRepository, never()).findById(any());
        verify(participantRepository, never()).save(any());
    }
}
