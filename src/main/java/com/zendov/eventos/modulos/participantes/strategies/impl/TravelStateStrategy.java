package com.zendov.eventos.modulos.participantes.strategies.impl;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.enums.LifecycleGate;
import com.zendov.eventos.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.eventos.shared.enums.EstadoTransporteEnum;
import com.zendov.eventos.shared.enums.ModuloEnum;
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
