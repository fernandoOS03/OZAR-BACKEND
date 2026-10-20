package com.zendov.modulos.participantes.strategies.impl;

import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.enums.LifecycleGate;
import com.zendov.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.shared.enums.ModuloEnum;
import org.springframework.stereotype.Component;

@Component
public class TravelStateStrategy implements ParticipantStateStrategy {

    @Override
    public ModuloEnum getModule() {
        return ModuloEnum.VIAJES;
    }

    @Override
    public LifecycleGate getGate() {
        return LifecycleGate.ADMISSION;
    }

    @Override
    public boolean isEnabled(EventConfiguration config) {
        return config.isViajesActivo();
    }

    @Override
    public boolean isSatisfied(ParticipantsEntity participant) {
        return participant.getEstadoTransporte() == EstadoTransporteEnum.ASIGNADO;
    }
}
