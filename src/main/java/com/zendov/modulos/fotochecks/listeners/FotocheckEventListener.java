package com.zendov.modulos.fotochecks.listeners;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.modulos.participantes.utils.CodigoViajeGenerator;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Listener de eventos para el módulo de Fotochecks / Acreditación.
 * Garantiza que si el módulo FOTOCHECKS está activo, el participante cuente con
 * su código de acreditación alfanumérico generado para el gafete/QR sin importar
 * si el módulo de VIAJES se encuentra inactivo.
 */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class FotocheckEventListener {

    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventModuleCapabilityService moduleCapabilityService;

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        EventoEntity evento = event.getEventoId() != null
                ? eventoRepository.findById(event.getEventoId()).orElse(null)
                : null;

        if (evento == null || !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.FOTOCHECKS)) {
            return;
        }

        ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
        if (participante == null) {
            return;
        }

        // Si el módulo de fotochecks está activo y el participante aún no tiene código asignado,
        // generar el código alfanumérico para su acreditación / gafete.
        if (participante.getCodigoViaje() == null || participante.getCodigoViaje().isBlank()) {
            participante.setCodigoViaje(CodigoViajeGenerator.generar());
            participantStateContextService.recalcularEstado(participante, evento);
            participantRepository.save(participante);
            log.info("Módulo Fotochecks activo: Código de acreditación generado para participante {}",
                    participante.getId());
        }
    }
}
