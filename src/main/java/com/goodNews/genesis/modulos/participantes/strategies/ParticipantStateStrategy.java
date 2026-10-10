package com.goodNews.genesis.modulos.participantes.strategies;

import com.goodNews.genesis.modulos.eventos.entities.EventConfiguration;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.enums.LifecycleGate;
import com.goodNews.genesis.shared.enums.ModuloEnum;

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
