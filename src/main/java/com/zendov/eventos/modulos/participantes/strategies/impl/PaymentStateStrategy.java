package com.zendov.eventos.modulos.participantes.strategies.impl;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.enums.LifecycleGate;
import com.zendov.eventos.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.eventos.shared.enums.EstadoPagoEnum;
import com.zendov.eventos.shared.enums.ModuloEnum;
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
