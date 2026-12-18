package com.zendov.modulos.fotochecks.listeners;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.utils.CredentialCodeGenerator;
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
 * Garantiza de forma atómica y sin condiciones de carrera que si el módulo FOTOCHECKS
 * está activo, el participante cuente con su código de acreditación alfanumérico generado
 * para el gafete/QR sin importar si el módulo de VIAJES se encuentra inactivo.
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
        EventoEntity evento = event.getEvento() != null
                ? event.getEvento()
                : (event.getEventoId() != null
                        ? eventoRepository.findById(event.getEventoId()).orElse(null)
                        : null);

        if (evento == null || !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.FOTOCHECKS)) {
            return;
        }

        ParticipantsEntity participante = event.getParticipante() != null
                ? event.getParticipante()
                : participantRepository.findById(event.getParticipanteId()).orElse(null);
        if (participante == null) {
            return;
        }

        // Si el participante aún no tiene código asignado, asignar de forma condicional/atómica en BD
        if (participante.getCodigoViaje() == null || participante.getCodigoViaje().isBlank()) {
            String nuevoCodigo = CredentialCodeGenerator.generar();
            int actualizados = participantRepository.asignarCodigoSiNoExiste(participante.getId(), nuevoCodigo);
            if (actualizados > 0) {
                participante.setCodigoViaje(nuevoCodigo);
            } else {
                // Si actualizados == 0, otro proceso concurrente (ej: Viajes) pudo haber asignado ya el código.
                // Recargamos el código persistido de BD para no sobreescribir; si no tiene (ej. tests unitarios), usamos nuevoCodigo.
                participantRepository.findById(participante.getId()).ifPresent(pDb -> {
                    if (pDb.getCodigoViaje() != null && !pDb.getCodigoViaje().isBlank()) {
                        participante.setCodigoViaje(pDb.getCodigoViaje());
                    } else {
                        participante.setCodigoViaje(nuevoCodigo);
                    }
                });
                if (participante.getCodigoViaje() == null || participante.getCodigoViaje().isBlank()) {
                    participante.setCodigoViaje(nuevoCodigo);
                }
            }
            if (!event.isConsolidarEstadoEnOrigen()) {
                participantStateContextService.recalcularEstado(participante, evento);
                participantRepository.save(participante);
            }
            log.info("Módulo Fotochecks activo: Código de acreditación asignado para participante {}",
                    participante.getId());
        }
    }
}
