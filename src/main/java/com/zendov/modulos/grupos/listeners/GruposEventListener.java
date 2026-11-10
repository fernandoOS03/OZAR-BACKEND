package com.zendov.modulos.grupos.listeners;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.shared.enums.ModuloEnum;

@Slf4j
@Component
@Order(50)
@RequiredArgsConstructor
public class GruposEventListener {

    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventModuleCapabilityService moduleCapabilityService;

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        EventoEntity evento = eventoRepository.findById(event.getEventoId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.GRUPOS)) {
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoGrupo(EstadoGrupoEnum.NO_APLICA);
                participantStateContextService.recalcularEstado(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere grupos. Participante {} marcado como NO_APLICA en grupo.",
                        event.getParticipanteId());
            }
        }
    }
}
