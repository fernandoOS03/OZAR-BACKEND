package com.goodNews.genesis.modulos.participantes.strategies.impl;

import com.goodNews.genesis.modulos.eventos.entities.EventConfiguration;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.enums.LifecycleGate;
import com.goodNews.genesis.modulos.participantes.strategies.ParticipantStateStrategy;
import com.goodNews.genesis.shared.enums.ModuloEnum;
import org.springframework.stereotype.Component;

@Component
public class FotocheckStateStrategy implements ParticipantStateStrategy {

    @Override
    public ModuloEnum getModule() {
        return ModuloEnum.FOTOCHECKS;
    }

    @Override
    public LifecycleGate getGate() {
        return LifecycleGate.LOGISTICS;
    }

    @Override
    public boolean isEnabled(EventConfiguration config) {
        return config.isFotochecksActivo();
    }

    @Override
    public boolean isSatisfied(ParticipantsEntity participant) {
        return participant.getCodigoViaje() != null && !participant.getCodigoViaje().isBlank();
    }
}
