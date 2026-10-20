package com.zendov.modulos.participantes.strategies;

import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.enums.LifecycleGate;
import com.zendov.shared.enums.ModuloEnum;

public interface ParticipantStateStrategy {

    /**
     * Módulo del sistema que gobierna esta estrategia.
     */
    ModuloEnum getModule();

    /**
     * Etapa del ciclo de vida (Gate) donde impacta la estrategia.
     */
    LifecycleGate getGate();

    /**
     * Evalúa si este módulo específico está habilitado para el evento.
     */
    boolean isEnabled(EventConfiguration config);

    /**
     * Evalúa si el participante cumple el criterio autónomo de este módulo.
     */
    boolean isSatisfied(ParticipantsEntity participant);
}
