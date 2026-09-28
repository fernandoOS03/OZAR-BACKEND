package com.goodNews.genesis.modulos.pagos.listeners;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;
import com.goodNews.genesis.modulos.pagos.repositories.AccountPayRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import com.goodNews.genesis.shared.services.EstadoGeneralService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
public class PagosEventListener {

    private final AccountPayRepository accountPayRepository;
    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final EstadoGeneralService estadoGeneralService;
    private final EventModuleCapabilityService moduleCapabilityService;

    public PagosEventListener(AccountPayRepository accountPayRepository,
                               EventoRepository eventoRepository,
                               ParticipantRepository participantRepository,
                               EstadoGeneralService estadoGeneralService,
                               EventModuleCapabilityService moduleCapabilityService) {
        this.accountPayRepository = accountPayRepository;
        this.eventoRepository = eventoRepository;
        this.participantRepository = participantRepository;
        this.estadoGeneralService = estadoGeneralService;
        this.moduleCapabilityService = moduleCapabilityService;
    }

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        // Verificar si el evento requiere pagos
        EventoEntity evento = eventoRepository.findById(event.getEventoId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)) {
            // El evento NO requiere pagos → marcar estado como NO_APLICA
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.NO_APLICA);
                estadoGeneralService.recalcular(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere pagos. Participante {} marcado como NO_APLICA en pago.", 
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere pagos → crear la cuenta de pago
        ParticipantsEntity participanteRef = new ParticipantsEntity();
        participanteRef.setId(event.getParticipanteId());

        AccountPayEntity accountPay = new AccountPayEntity();
        accountPay.setParticipante(participanteRef);
        accountPayRepository.save(accountPay);
        log.info("Cuenta de pago creada para participante {}", event.getParticipanteId());
    }
}
