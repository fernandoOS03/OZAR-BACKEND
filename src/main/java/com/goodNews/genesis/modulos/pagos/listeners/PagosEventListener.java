package com.goodNews.genesis.modulos.pagos.listeners;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;
import com.goodNews.genesis.modulos.pagos.entities.TarifaConfigEntity;
import com.goodNews.genesis.modulos.pagos.repositories.AccountPayRepository;
import com.goodNews.genesis.modulos.pagos.repositories.TarifaConfigRepository;
import com.goodNews.genesis.modulos.pagos.services.TarifaEvaluatorService;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.MonedasEnum;
import com.goodNews.genesis.shared.events.ParticipanteRegistradoEvent;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.goodNews.genesis.core.security.services.EventModuleCapabilityService;
import com.goodNews.genesis.shared.enums.ModuloEnum;

@Slf4j
@Component
public class PagosEventListener {

    private final AccountPayRepository accountPayRepository;
    private final EventoRepository eventoRepository;
    private final ParticipantRepository participantRepository;
    private final TarifaConfigRepository tarifaConfigRepository;
    private final TarifaEvaluatorService tarifaEvaluatorService;
    private final ParticipantStateContextService participantStateContextService;
    private final EventModuleCapabilityService moduleCapabilityService;

    public PagosEventListener(AccountPayRepository accountPayRepository,
                               EventoRepository eventoRepository,
                               ParticipantRepository participantRepository,
                               TarifaConfigRepository tarifaConfigRepository,
                               TarifaEvaluatorService tarifaEvaluatorService,
                               ParticipantStateContextService participantStateContextService,
                               EventModuleCapabilityService moduleCapabilityService) {
        this.accountPayRepository = accountPayRepository;
        this.eventoRepository = eventoRepository;
        this.participantRepository = participantRepository;
        this.tarifaConfigRepository = tarifaConfigRepository;
        this.tarifaEvaluatorService = tarifaEvaluatorService;
        this.participantStateContextService = participantStateContextService;
        this.moduleCapabilityService = moduleCapabilityService;
    }

    @EventListener
    @Transactional
    public void onParticipanteRegistrado(ParticipanteRegistradoEvent event) {
        EventoEntity evento = event.getEventoId() != null 
                ? eventoRepository.findById(event.getEventoId()).orElse(null) 
                : null;

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)) {
            // El evento NO requiere pagos → marcar estado como NO_APLICA
            ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.NO_APLICA);
                participantStateContextService.recalcularEstado(participante, evento);
                participantRepository.save(participante);
                log.info("Evento no requiere pagos. Participante {} marcado como NO_APLICA en pago.", 
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere pagos → evaluar tarifa y crear la cuenta de pago
        ParticipantsEntity participante = participantRepository.findById(event.getParticipanteId()).orElse(null);
        if (participante == null) {
            log.warn("No se encontró el participante {} para inicializar cuenta de pago", event.getParticipanteId());
            return;
        }

        AccountPayEntity accountPay = accountPayRepository.findByParticipanteId(participante.getId())
                .orElseGet(() -> {
                    AccountPayEntity nueva = new AccountPayEntity();
                    nueva.setParticipante(participante);
                    return nueva;
                });

        boolean cuentaNueva = accountPay.getId() == null;
        if (cuentaNueva) {
            accountPay.setTotalAbonado(BigDecimal.ZERO);
            accountPay.setEstado(EstadoPagoEnum.PENDIENTE);
        }

        if (cuentaNueva) {
            TarifaConfigEntity tarifa = null;
            try {
                List<TarifaConfigEntity> tarifasVigentes = tarifaConfigRepository.buscarTarifasVigentes(LocalDate.now());
                if (tarifasVigentes != null && !tarifasVigentes.isEmpty()) {
                    tarifa = tarifaEvaluatorService.evaluarTarifa(participante, tarifasVigentes);
                }
            } catch (Exception ex) {
                log.warn("No se pudo evaluar la tarifa para el participante {}: {}. Se continuará con tarifa 0.",
                        participante.getId(), ex.getMessage());
            }

            MonedasEnum monedaSeleccionada = MonedasEnum.USD;
            if (tarifa != null && tarifa.getPrecios() != null && !tarifa.getPrecios().isEmpty()) {
                BigDecimal precioUsd = tarifa.getPrecios().get(MonedasEnum.USD);
                if (precioUsd != null) {
                    accountPay.setTarifaEstimada(precioUsd);
                    accountPay.setCodigoMoneda(MonedasEnum.USD);
                } else {
                    Map.Entry<MonedasEnum, BigDecimal> firstEntry = tarifa.getPrecios().entrySet().iterator().next();
                    accountPay.setTarifaEstimada(firstEntry.getValue());
                    accountPay.setCodigoMoneda(firstEntry.getKey());
                    monedaSeleccionada = firstEntry.getKey();
                }
            } else {
                accountPay.setCodigoMoneda(monedaSeleccionada);
                accountPay.setTarifaEstimada(BigDecimal.ZERO);
            }
        }

        accountPay = accountPayRepository.save(accountPay);

        participante.setAccountPay(accountPay);
        if (cuentaNueva) {
            participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        }
        if (evento != null) {
            participantStateContextService.recalcularEstado(participante, evento);
        }
        participantRepository.save(participante);

        log.info("Cuenta de pago creada para participante {} con tarifa estimada: {} {}", 
                participante.getId(), accountPay.getTarifaEstimada(), accountPay.getCodigoMoneda());
    }
}
