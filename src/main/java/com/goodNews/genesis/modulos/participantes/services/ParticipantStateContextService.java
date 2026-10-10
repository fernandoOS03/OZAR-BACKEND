package com.goodNews.genesis.modulos.participantes.services;

import com.goodNews.genesis.modulos.eventos.entities.EventConfiguration;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.enums.LifecycleGate;
import com.goodNews.genesis.modulos.participantes.strategies.ParticipantStateStrategy;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.events.ParticipanteConfirmadoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ParticipantStateContextService {

    private final List<ParticipantStateStrategy> strategies;
    private final ApplicationEventPublisher applicationEventPublisher;

    public record GateEvaluation(boolean admissionPassed, boolean logisticsPassed) {}

    /**
     * Evalúa la configuración del evento y recalcula dinámicamente el estado del participante
     * sin cadenas de if/else hardcodeadas, aplicando las estrategias de los módulos habilitados.
     */
    public EstadoGeneralEnum recalcularEstado(ParticipantsEntity participant, EventConfiguration config) {
        boolean admissionPassed = isGateSatisfied(LifecycleGate.ADMISSION, participant, config);
        boolean logisticsPassed = isGateSatisfied(LifecycleGate.LOGISTICS, participant, config);

        EstadoGeneralEnum nuevoEstado = switch (new GateEvaluation(admissionPassed, logisticsPassed)) {
            case GateEvaluation(boolean adm, boolean log) when !adm -> EstadoGeneralEnum.INSCRITO;
            case GateEvaluation(boolean adm, boolean log) when !log -> EstadoGeneralEnum.CONFIRMADO;
            case GateEvaluation(boolean adm, boolean log)           -> EstadoGeneralEnum.COMPLETADO;
        };

        participant.setEstadoGeneral(nuevoEstado);
        return nuevoEstado;
    }

    public EstadoGeneralEnum recalcularEstado(ParticipantsEntity participant, EventoEntity evento) {
        return recalcularEstado(participant, EventConfiguration.fromEvento(evento));
    }

    /**
     * Recalcula el estado y dispara el evento de confirmación si el participante transicionó
     * desde INSCRITO a CONFIRMADO o COMPLETADO.
     */
    public boolean recalcularYNotificar(ParticipantsEntity participant, EventoEntity evento) {
        EstadoGeneralEnum anterior = participant.getEstadoGeneral();
        recalcularEstado(participant, evento);

        boolean transicionConfirmado = anterior == EstadoGeneralEnum.INSCRITO
                && (participant.getEstadoGeneral() == EstadoGeneralEnum.CONFIRMADO || participant.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO);

        if (transicionConfirmado) {
            log.info("Participante {} transicionó a {} en evento '{}'",
                    participant.getId(), participant.getEstadoGeneral(), evento.getNombre());
            applicationEventPublisher.publishEvent(
                    new ParticipanteConfirmadoEvent(this, participant.getId(), evento.getId(), evento.getTenantId(), evento.isRequiereBoletos()));
        }

        return transicionConfirmado;
    }

    /**
     * Valida si todas las estrategias activas asociadas a un Gate se encuentran satisfechas.
     * Si no hay módulos activos en el Gate (conjunto vacío), allMatch retorna true por definición formal.
     */
    public boolean isGateSatisfied(LifecycleGate gate, ParticipantsEntity participant, EventConfiguration config) {
        return strategies.stream()
                .filter(strategy -> strategy.getGate() == gate)
                .filter(strategy -> strategy.isEnabled(config))
                .allMatch(strategy -> strategy.isSatisfied(participant));
    }
}
