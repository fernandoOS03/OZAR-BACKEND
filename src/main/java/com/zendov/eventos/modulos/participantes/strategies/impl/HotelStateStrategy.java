package com.zendov.eventos.modulos.participantes.strategies.impl;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.enums.LifecycleGate;
import com.zendov.eventos.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.eventos.shared.enums.EstadoHospedajeEnum;
import com.zendov.eventos.shared.enums.ModuloEnum;
import org.springframework.stereotype.Component;

@Component
public class HotelStateStrategy implements ParticipantStateStrategy {

    @Override
    public ModuloEnum getModule() {
        return ModuloEnum.HOSPEDAJE;
    }

    @Override
    public LifecycleGate getGate() {
        return LifecycleGate.LOGISTICS;
    }

    @Override
    public boolean isEnabled(EventConfiguration config) {
        return config.isHotelesActivo();
    }

    @Override
    public boolean isSatisfied(ParticipantsEntity participant) {
        return participant.getEstadoHospedaje() == EstadoHospedajeEnum.ASIGNADO;
    }
}
