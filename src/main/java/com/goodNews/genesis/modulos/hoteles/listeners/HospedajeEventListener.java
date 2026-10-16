package com.goodNews.genesis.modulos.hoteles.listeners;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
public class HospedajeEventListener {

    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventModuleCapabilityService moduleCapabilityService;

    public HospedajeEventListener(EventoRepository eventoRepository,
                                   ParticipantRepository participantRepository,
                                   ParticipantStateContextService participantStateContextService,
                                   EventModuleCapabilityService moduleCapabilityService) {
        this.eventoRepository = eventoRepository;
        this.participantRepository = participantRepository;
        this.participantStateContextService = participantStateContextService;
        this.moduleCapabilityService = moduleCapabilityService;
    }

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        EventoEntity evento = eventoRepository.findById(event.getEventoId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.HOSPEDAJE)) {
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoHospedaje(EstadoHospedajeEnum.NO_APLICA);
                participantStateContextService.recalcularEstado(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere hoteles. Participante {} marcado como NO_APLICA en hospedaje.",
                        event.getParticipanteId());
            }
        }
    }
}
