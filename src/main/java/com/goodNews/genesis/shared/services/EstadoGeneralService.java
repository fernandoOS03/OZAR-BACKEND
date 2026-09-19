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

@Slf4j
@Service
@RequiredArgsConstructor
public class EstadoGeneralService {

    private final ApplicationEventPublisher applicationEventPublisher;

    /**
     * Recalcula el estadoGeneral de un participante basándose
     * solo en los módulos habilitados para el evento.
     * Los módulos deshabilitados se ignoran (equivalente a NO_APLICA).
     */
    public void recalcular(ParticipantsEntity participante, EventoEntity evento) {
        boolean tier1Ok = true; // Responsabilidad del participante (pagos, viajes)
        boolean tier2Ok = true; // Responsabilidad de logística (grupos, hoteles)

        if (evento.isRequierePagos()) {
            tier1Ok &= participante.getEstadoPago() == EstadoPagoEnum.COMPLETADO;
        }
        if (evento.isRequiereViajes()) {
            tier1Ok &= participante.getEstadoTransporte() == EstadoTransporteEnum.ASIGNADO;
        }

        if (evento.isRequiereGrupos()) {
            tier2Ok &= participante.getEstadoGrupo() == EstadoGrupoEnum.ASIGNADO;
        }
        if (evento.isRequiereHoteles()) {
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

    /**
     * Recalcula el estadoGeneral y publica ParticipanteConfirmadoEvent
     * si hubo una transición de INSCRITO → CONFIRMADO (o COMPLETADO).
     *
     * @return true si se publicó el evento (hubo transición a CONFIRMADO)
     */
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
