package com.zendov.eventos.modulos.participantes.strategies.impl;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.enums.LifecycleGate;
import com.zendov.eventos.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.eventos.shared.enums.EstadoGrupoEnum;
import com.zendov.eventos.shared.enums.ModuloEnum;
import org.springframework.stereotype.Component;

@Component
public class GroupStateStrategy implements ParticipantStateStrategy {

    @Override
    public ModuloEnum getModule() {
        return ModuloEnum.GRUPOS;
    }

    @Override
    public LifecycleGate getGate() {
        return LifecycleGate.LOGISTICS;
    }

    @Override
    public boolean isEnabled(EventConfiguration config) {
        return config.isGruposActivo();
    }

    @Override
    public boolean isSatisfied(ParticipantsEntity participant) {
        return participant.getEstadoGrupo() == EstadoGrupoEnum.ASIGNADO;
    }
}
