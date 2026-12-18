package com.zendov.modulos.pagos.listeners;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.services.TarifaEvaluatorService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.core.annotation.Order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.shared.enums.ModuloEnum;

@Slf4j
@Component
@Order(30)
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
        EventoEntity evento = event.getEvento() != null
                ? event.getEvento()
                : (event.getEventoId() != null
                        ? eventoRepository.findById(event.getEventoId()).orElse(null)
                        : null);

        ParticipantsEntity participante = event.getParticipante() != null
                ? event.getParticipante()
                : participantRepository.findById(event.getParticipanteId()).orElse(null);

        if (evento != null && !moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)) {
            // El evento NO requiere pagos → marcar estado como NO_APLICA
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.NO_APLICA);
                if (!event.isConsolidarEstadoEnOrigen()) {
                    participantStateContextService.recalcularEstado(participante, evento);
                    participantRepository.save(participante);
                }
                log.info("Evento no requiere pagos. Participante {} marcado como NO_APLICA en pago.",
                        event.getParticipanteId());
            }
            return;
        }

        // El evento SÍ requiere pagos → evaluar tarifa y crear la cuenta de pago
        if (participante == null) {
            log.warn("No se encontró el participante {} para inicializar cuenta de pago", event.getParticipanteId());
            return;
        }

        AccountPayEntity accountPay = event.isConsolidarEstadoEnOrigen()
                ? crearNuevaCuentaPago(participante)
                : accountPayRepository.findByParticipanteId(participante.getId())
                        .orElseGet(() -> crearNuevaCuentaPago(participante));

        boolean cuentaNueva = accountPay.getId() == null;
        if (cuentaNueva) {
            accountPay.setTotalAbonado(BigDecimal.ZERO);

            List<TarifaConfigEntity> tarifasVigentes = tarifaConfigRepository.buscarTarifasVigentes(LocalDate.now());
            TarifaConfigEntity tarifa = null;

            boolean tieneTarifasPersonalizadas = tarifasVigentes != null && tarifasVigentes.stream().anyMatch(t -> !t.isEsTarifaBase());

            if (tieneTarifasPersonalizadas) {
                // Modo Tarifas Personalizadas: evalúa las reglas condicionales (sin fallback)
                try {
                    tarifa = tarifaEvaluatorService.evaluarTarifa(participante, tarifasVigentes);
                } catch (Exception ex) {
                    log.warn("Error al evaluar tarifas vigentes para el participante {}: {}.",
                            participante.getId(), ex.getMessage());
                }
            } else {
                TarifaConfigEntity tarifaBase = tarifasVigentes != null
                        ? tarifasVigentes.stream().filter(TarifaConfigEntity::isEsTarifaBase).findFirst().orElse(null)
                        : null;
                if (tarifaBase == null) {
                    tarifaBase = tarifaConfigRepository.findFirstByEsTarifaBaseTrue().orElse(null);
                }
                // Modo Tarifa Única General: aplica el precio fijo para todos los participantes
                if (tarifaBase != null) {
                    tarifa = tarifaBase;
                }
            }

            MonedasEnum monedaSeleccionada = MonedasEnum.PEN;
            BigDecimal precioFinal = BigDecimal.ZERO;

            if (tarifa == null) {
                participante.setCategoriaTarifa(null);
                participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                accountPay.setCodigoMoneda(MonedasEnum.PEN);
                accountPay.setTarifaEstimada(null);
                accountPay.setTarifaCongelada(null);
                accountPay.setTotalAbonado(BigDecimal.ZERO);
                accountPay.setEstado(EstadoPagoEnum.PENDIENTE);
            } else {
                if (tarifa.getPrecios() != null && !tarifa.getPrecios().isEmpty()) {
                    MonedasEnum monedaCuenta = accountPay.getCodigoMoneda();
                    if (monedaCuenta != null && tarifa.getPrecios().containsKey(monedaCuenta)) {
                        monedaSeleccionada = monedaCuenta;
                        precioFinal = tarifa.getPrecios().get(monedaCuenta);
                    } else if (tarifa.getPrecios().containsKey(MonedasEnum.PEN)) {
                        monedaSeleccionada = MonedasEnum.PEN;
                        precioFinal = tarifa.getPrecios().get(MonedasEnum.PEN);
                    } else {
                        Map.Entry<MonedasEnum, BigDecimal> firstEntry = tarifa.getPrecios().entrySet().iterator().next();
                        monedaSeleccionada = firstEntry.getKey();
                        precioFinal = firstEntry.getValue();
                    }
                }

                if (tarifa.getNombre() != null && !tarifa.getNombre().isBlank()) {
                    participante.setCategoriaTarifa(tarifa.getNombre());
                }

                accountPay.setCodigoMoneda(monedaSeleccionada);
                if (precioFinal == null || precioFinal.compareTo(BigDecimal.ZERO) == 0) {
                    accountPay.setTarifaEstimada(BigDecimal.ZERO);
                    accountPay.setTarifaCongelada(BigDecimal.ZERO);
                    accountPay.setEstado(EstadoPagoEnum.EXONERADO);
                    participante.setEstadoPago(EstadoPagoEnum.EXONERADO);
                } else {
                    accountPay.setTarifaEstimada(precioFinal);
                    accountPay.setTarifaCongelada(null);
                    accountPay.setEstado(EstadoPagoEnum.PENDIENTE);
                    participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                }
            }
        }

        AccountPayEntity guardada = accountPayRepository.save(accountPay);
        if (guardada != null) {
            accountPay = guardada;
        }

        participante.setAccountPay(accountPay);
        if (!event.isConsolidarEstadoEnOrigen()) {
            if (evento != null) {
                participantStateContextService.recalcularEstado(participante, evento);
            }
            participantRepository.save(participante);
        }

        log.info("Cuenta de pago creada para participante {} con tarifa estimada: {} {}",
                participante.getId(), accountPay.getTarifaEstimada(), accountPay.getCodigoMoneda());
    }

    private AccountPayEntity crearNuevaCuentaPago(ParticipantsEntity participante) {
        AccountPayEntity nueva = new AccountPayEntity();
        nueva.setParticipante(participante);
        return nueva;
    }
}
