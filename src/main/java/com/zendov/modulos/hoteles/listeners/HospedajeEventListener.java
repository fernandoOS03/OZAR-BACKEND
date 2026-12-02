package com.zendov.modulos.hoteles.listeners;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.shared.enums.ModuloEnum;

@Slf4j
@Component
@Order(40)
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
        EventoEntity evento = event.getEvento() != null
                ? event.getEvento()
                : (event.getEventoId() != null
                        ? eventoRepository.findById(event.getEventoId()).orElse(null)
                        : null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.HOSPEDAJE)) {
            ParticipantsEntity participante = event.getParticipante() != null
                    ? event.getParticipante()
                    : participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoHospedaje(EstadoHospedajeEnum.NO_APLICA);
                if (!event.isConsolidarEstadoEnOrigen()) {
                    participantStateContextService.recalcularEstado(participante, evento);
                    participantRepository.save(participante);
                }
                log.info("Evento no requiere hoteles. Participante {} marcado como NO_APLICA en hospedaje.",
                        event.getParticipanteId());
            }
        }
    }
}
