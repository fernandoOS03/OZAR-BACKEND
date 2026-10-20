package com.zendov.modulos.participantes.services;

import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.enums.LifecycleGate;
import com.zendov.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.events.ParticipanteConfirmadoEvent;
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
    private final EventConfigurationRepository eventConfigurationRepository;

    public record GateEvaluation(boolean admissionPassed, boolean logisticsPassed) {
    }

    /**
     * Evalúa la configuración del evento y recalcula dinámicamente el estado del
     * participante
     * sin cadenas de if/else hardcodeadas, aplicando las estrategias de los módulos
     * habilitados.
     */
    public EstadoGeneralEnum recalcularEstado(ParticipantsEntity participant, EventConfiguration config) {
        boolean admissionPassed = isGateSatisfied(LifecycleGate.ADMISSION, participant, config);
        boolean logisticsPassed = isGateSatisfied(LifecycleGate.LOGISTICS, participant, config);

        EstadoGeneralEnum nuevoEstado = switch (new GateEvaluation(admissionPassed, logisticsPassed)) {
            case GateEvaluation(boolean adm, boolean log) when !adm -> EstadoGeneralEnum.INSCRITO;
            case GateEvaluation(boolean adm, boolean log) when !log -> EstadoGeneralEnum.CONFIRMADO;
            case GateEvaluation(boolean adm, boolean log) -> EstadoGeneralEnum.COMPLETADO;
        };

        participant.setEstadoGeneral(nuevoEstado);
        return nuevoEstado;
    }

    public EstadoGeneralEnum recalcularEstado(ParticipantsEntity participant, EventoEntity evento) {
        EventConfiguration config = resolverConfiguracion(evento);
        return recalcularEstado(participant, config);
    }

    /**
     * Recalcula el estado y dispara el evento de confirmación si el participante
     * transicionó
     * desde INSCRITO a CONFIRMADO o COMPLETADO.
     */
    public boolean recalcularYNotificar(ParticipantsEntity participant, EventoEntity evento) {
        EventConfiguration config = resolverConfiguracion(evento);
        return recalcularYNotificar(participant, evento, config);
    }

    public boolean recalcularYNotificar(ParticipantsEntity participant, EventoEntity evento,
            EventConfiguration config) {
        EstadoGeneralEnum anterior = participant.getEstadoGeneral();
        recalcularEstado(participant, config);

        boolean transicionConfirmado = anterior == EstadoGeneralEnum.INSCRITO
                && (participant.getEstadoGeneral() == EstadoGeneralEnum.CONFIRMADO
                        || participant.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO);

        if (transicionConfirmado) {
            log.info("Participante {} transicionó a {} en evento '{}'",
                    participant.getId(), participant.getEstadoGeneral(),
                    evento != null ? evento.getNombre() : "desconocido");
            boolean requiereBoletos = config != null && config.isBoletosActivo();
            applicationEventPublisher.publishEvent(
                    new ParticipanteConfirmadoEvent(
                            this,
                            participant.getId(),
                            evento != null ? evento.getId() : null,
                            evento != null ? evento.getTenantId() : null,
                            requiereBoletos));
        }

        return transicionConfirmado;
    }

    /**
     * Valida si todas las estrategias activas asociadas a un Gate se encuentran
     * satisfechas.
     * Si no hay módulos activos en el Gate (conjunto vacío), allMatch retorna true
     * por definición formal.
     */
    public boolean isGateSatisfied(LifecycleGate gate, ParticipantsEntity participant, EventConfiguration config) {
        return strategies.stream()
                .filter(strategy -> strategy.getGate() == gate)
                .filter(strategy -> config != null && strategy.isEnabled(config))
                .allMatch(strategy -> strategy.isSatisfied(participant));
    }

    private EventConfiguration resolverConfiguracion(EventoEntity evento) {
        if (evento == null) {
            return null;
        }
        if (evento.getConfiguration() != null) {
            return evento.getConfiguration();
        }
        if (evento.getId() != null) {
            return eventConfigurationRepository.findByEventoId(evento.getId())
                    .orElseGet(() -> EventConfiguration.defaultForEvento(evento));
        }
        return EventConfiguration.defaultForEvento(evento);
    }
}
