package com.goodNews.genesis.modulos.participantes.strategies.impl;

import com.goodNews.genesis.modulos.eventos.entities.EventConfiguration;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.enums.LifecycleGate;
import com.goodNews.genesis.modulos.participantes.strategies.ParticipantStateStrategy;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.ModuloEnum;
import org.springframework.stereotype.Component;

@Component
public class PaymentStateStrategy implements ParticipantStateStrategy {

    @Override
    public ModuloEnum getModule() {
        return ModuloEnum.PAGOS;
    }

    @Override
    public LifecycleGate getGate() {
        return LifecycleGate.ADMISSION;
    }

    @Override
    public boolean isEnabled(EventConfiguration config) {
        return config.isPagosActivo();
    }

    @Override
    public boolean isSatisfied(ParticipantsEntity participant) {
        return participant.getEstadoPago() == EstadoPagoEnum.COMPLETADO;
    }
}
