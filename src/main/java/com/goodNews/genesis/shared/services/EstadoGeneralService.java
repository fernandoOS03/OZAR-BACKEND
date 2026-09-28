package com.goodNews.genesis.shared.services;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoGrupoEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.EstadoTransporteEnum;
import com.goodNews.genesis.shared.events.ParticipanteConfirmadoEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Service
@RequiredArgsConstructor
public class EstadoGeneralService {

    private final ApplicationEventPublisher applicationEventPublisher;
    private final EventModuleCapabilityService moduleCapabilityService;

    public void recalcular(ParticipantsEntity participante, EventoEntity evento) {
        boolean tier1Ok = true;
        boolean tier2Ok = true;

        if (moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)) {
            tier1Ok &= participante.getEstadoPago() == EstadoPagoEnum.COMPLETADO;
        }
        if (moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.VIAJES)) {
            tier1Ok &= participante.getEstadoTransporte() == EstadoTransporteEnum.ASIGNADO;
        }

        if (moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.GRUPOS)) {
            tier2Ok &= participante.getEstadoGrupo() == EstadoGrupoEnum.ASIGNADO;
        }
        if (moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.HOSPEDAJE)) {
            tier2Ok &= participante.getEstadoHospedaje() == EstadoHospedajeEnum.ASIGNADO;
        }

        if (!tier1Ok) {
            participante.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);
        } else if (!tier2Ok) {
            participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        } else {
            participante.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);
        }
    }

    public boolean recalcularYNotificar(ParticipantsEntity participante, EventoEntity evento) {
        EstadoGeneralEnum anterior = participante.getEstadoGeneral();
        recalcular(participante, evento);

        boolean transicionConfirmado = anterior == EstadoGeneralEnum.INSCRITO
                && (participante.getEstadoGeneral() == EstadoGeneralEnum.CONFIRMADO || participante.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO);

        if (transicionConfirmado) {
            log.info("Participante {} transicionó a CONFIRMADO en evento '{}'",
                    participante.getId(), evento.getNombre());
            applicationEventPublisher.publishEvent(
                    new ParticipanteConfirmadoEvent(this, participante.getId(), evento.getId(), evento.getTenantId(), evento.isRequiereBoletos()));
        }

        return transicionConfirmado;
    }
}
