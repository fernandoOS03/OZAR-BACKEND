package com.zendov.eventos.modulos.participantes.strategies;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.enums.LifecycleGate;
import com.zendov.eventos.shared.enums.ModuloEnum;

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
