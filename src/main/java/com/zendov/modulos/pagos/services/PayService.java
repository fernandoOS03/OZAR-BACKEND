package com.zendov.modulos.pagos.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.pagos.dtos.CuentaCobroResumenDTO;
import com.zendov.modulos.pagos.dtos.TransaccionDTO;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import org.springframework.context.ApplicationEventPublisher;

import com.zendov.modulos.pagos.dtos.PricingRuleDTO;
import com.zendov.modulos.pagos.dtos.PricingRulesConfigDTO;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PayService {

    private final TarifaConfigRepository tarifaConfigRepository;
    private final AccountPayRepository accountPayRepository;
    private final TransaccionRepository transaccionRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventoRepository eventoRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TarifaEvaluatorService tarifaEvaluatorService;
    private final FormPricingValidationService formPricingValidationService;
    private final com.zendov.modulos.reportes.services.ReportesService reportesService;

    @Transactional(readOnly = true)
    public Page<CuentaCobroResumenDTO> listarCuentas(EstadoPagoEnum estadoPago, String search, Pageable pageable) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        return accountPayRepository.buscarResumenes(estadoPago, normalizedSearch, pageable)
                .map(row -> new CuentaCobroResumenDTO(
                        row.getCuentaPagoId(), row.getParticipanteId(), row.getDocumento(),
                        row.getNombreCompleto(), row.getCategoriaTarifa(), row.getCodigoMoneda(),
                        row.getMontoObjetivo(), row.getTotalAbonado(), row.getSaldoPendiente(),
                        row.getEstadoPago(), row.getFechaUltimoMovimiento()));
    }

    @Transactional(readOnly = true)
    public List<TransaccionDTO> listarTransacciones(UUID cuentaPagoId) {
        if (!accountPayRepository.existsById(cuentaPagoId)) {
            throw new ResourceNotFoundException("Cuenta de pago no encontrada para el ID: " + cuentaPagoId);
        }
        return transaccionRepository.findByAccountPayId(cuentaPagoId).stream()
                .map(TransaccionDTO::new)
                .toList();
    }

    /**
     * Calcula la tarifa estimada para un participante considerando su tarifa
     * base/condicional
     * y los recargos o descuentos de las respuestas a su formulario dinámico.
     */
    @Transactional
    public BigDecimal calcularTarifaEstimada(
            ParticipantsEntity participante,
            MonedasEnum moneda,
            List<PricingRuleDTO> reglasFormulario) {
        if (participante == null) {
            throw new BadRequestException("El participante no puede ser nulo para calcular la tarifa");
        }

        List<TarifaConfigEntity> tarifasActivas = tarifaConfigRepository
                .buscarTarifasVigentes(LocalDate.now());

        if (tarifasActivas.isEmpty()) {
            throw new ResourceNotFoundException("No hay tarifas configuradas para la fecha actual");
        }

        TarifaConfigEntity tarifaAplicable = tarifaEvaluatorService.evaluarTarifa(participante, tarifasActivas);
        if (tarifaAplicable == null) {
            throw new BadRequestException(
                    "El participante no cumple con las reglas de ninguna tarifa y no existe tarifa base configurada.");
        }

        List<String> reglasAplicadas = new ArrayList<>();
        return formPricingValidationService.calcularTarifaTotalConFormulario(
                tarifaAplicable,
                moneda,
                reglasFormulario,
                participante.getRespuestasDinamicas(),
                reglasAplicadas);
    }

    /**
     * Inicializa o actualiza la cuenta de pago del participante con la tarifa
     * estimada calculada
     * a partir de la tarifa del evento y los recargos/descuentos del formulario
     * dinámico.
     */
    @Transactional
    public AccountPayEntity inicializarCuentaConTarifaFormulario(
            ParticipantsEntity participante,
            MonedasEnum moneda,
            List<PricingRuleDTO> reglasFormulario) {
        BigDecimal tarifaFinal = calcularTarifaEstimada(participante, moneda, reglasFormulario);

        AccountPayEntity cuenta = accountPayRepository.findByParticipanteId(participante.getId())
                .orElseGet(() -> {
                    AccountPayEntity nueva = new AccountPayEntity();
                    nueva.setParticipante(participante);
                    return nueva;
                });

        cuenta.setTarifaEstimada(tarifaFinal);
        cuenta.setTarifaCongelada(tarifaFinal);
        cuenta.setCodigoMoneda(moneda);
        if (cuenta.getTotalAbonado() == null) {
            cuenta.setTotalAbonado(BigDecimal.ZERO);
        }
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);

        return accountPayRepository.save(cuenta);
    }

    @Transactional
    public AbonoResponseDTO registrarNuevoAbono(AbonoRequestDTO dto) {
        AccountPayEntity cuenta = resolverCuenta(dto);

        if (cuenta.getTarifaCongelada() == null) {
            if (cuenta.getTarifaEstimada() == null || cuenta.getTarifaEstimada().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("La cuenta no tiene una tarifa estimada válida para congelar");
            }
            cuenta.setTarifaCongelada(cuenta.getTarifaEstimada());
            if (cuenta.getCodigoMoneda() == null) {
                cuenta.setCodigoMoneda(parsearMoneda(dto.tipoMoneda()));
            }

        } else {
            if (cuenta.getCodigoMoneda() == null) {
                throw new BadRequestException(
                        "Esta cuenta tiene una tarifa congelada pero sin moneda registrada. " +
                                "Por favor, contacta al administrador del sistema para corregir el registro " +
                                "(ID cuenta: " + cuenta.getId() + ").");
            }

            MonedasEnum monedaEnviada = parsearMoneda(dto.tipoMoneda());
            if (cuenta.getCodigoMoneda() != monedaEnviada) {
                throw new BadRequestException(
                        "Transacción rechazada. Esta cuenta está configurada para pagos exclusivamente en " +
                                cuenta.getCodigoMoneda().getNombre() + " (" + cuenta.getCodigoMoneda().name() + ").");
            }
        }

        TransaccionEntity transaccion = new TransaccionEntity();
        transaccion.setMonto(dto.montoIngresado());
        transaccion.setCodigoMoneda(dto.tipoMoneda());
        transaccion.setTipo(TipoTransaccionEnum.ABONO);
        transaccion.setMetodoPago(dto.metodoPago());
        transaccion.setEntidadFinanciera(dto.entidadFinanciera());
        transaccion.setNumeroOperacion(dto.numeroOperacion());
        transaccion.setAccountPay(cuenta);

        BigDecimal totalAbonado = cuenta.getTotalAbonado() != null ? cuenta.getTotalAbonado() : BigDecimal.ZERO;
        BigDecimal nuevoTotal = totalAbonado.add(dto.montoIngresado());
        BigDecimal limiteFisico = cuenta.getTarifaCongelada().multiply(BigDecimal.valueOf(1.01));
        if (nuevoTotal.compareTo(limiteFisico) > 0) {
            throw new UnprocessableEntityException("El abono excede el saldo permitido para la tarifa congelada");
        }
        transaccionRepository.save(transaccion);
        cuenta.setTotalAbonado(nuevoTotal);

        BigDecimal tarifaCongelada = cuenta.getTarifaCongelada() != null ? cuenta.getTarifaCongelada()
                : BigDecimal.ZERO;
        if (tarifaCongelada.signum() > 0
                && nuevoTotal.compareTo(tarifaCongelada.multiply(new BigDecimal("1.01"))) > 0) {
            throw new BadRequestException("El abono excede el saldo permitido para esta cuenta.");
        }
        boolean yaCompletado = cuenta.getEstado() == EstadoPagoEnum.COMPLETADO;

        ParticipantsEntity participante = cuenta.getParticipante();
        EventoEntity evento = resolverEvento();

        if (yaCompletado || nuevoTotal.compareTo(tarifaCongelada) >= 0) {
            cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.COMPLETADO);
                if (evento != null) {
                    participantStateContextService.recalcularYNotificar(participante, evento);
                }
                participantRepository.save(participante);
            }
        } else {
            cuenta.setEstado(EstadoPagoEnum.PARCIAL);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.PARCIAL);
                if (evento != null) {
                    participantStateContextService.recalcularEstado(participante, evento);
                }
                participantRepository.save(participante);
            }
        }

        try {
            accountPayRepository.save(cuenta);
        } catch (OptimisticLockingFailureException e) {
            throw new BadRequestException(
                    "El pago no pudo procesarse porque otro pago fue registrado al mismo tiempo. " +
                            "Por favor, recarga y vuelve a intentarlo.");
        }

        if (participante != null && evento != null) {
            applicationEventPublisher.publishEvent(
                    new CorreoDisparadorEvent(
                            this,
                            TipoDisparadorEnum.CONFIRMACION_PAGO,
                            participante.getId(),
                            evento.getId(),
                            evento.getTenantId()));
        }
        if (evento != null && reportesService != null) {
            reportesService.invalidarCacheEvento(evento.getId());
        }

        double porcentaje = tarifaCongelada.compareTo(BigDecimal.ZERO) > 0
                ? nuevoTotal.divide(tarifaCongelada, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                        .doubleValue()
                : 0.0;
        String estadoName = cuenta.getEstado() != null ? cuenta.getEstado().name() : EstadoPagoEnum.PENDIENTE.name();
        return new AbonoResponseDTO(estadoName, cuenta.getTotalAbonado(), cuenta.getTarifaCongelada(), porcentaje);
    }

    private AccountPayEntity resolverCuenta(AbonoRequestDTO dto) {
        return accountPayRepository.findById(dto.cuentaId())
                .or(() -> accountPayRepository.findByParticipanteId(dto.cuentaId()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Cuenta de pago no encontrada para el ID: " + dto.cuentaId()));
    }

    private MonedasEnum parsearMoneda(String tipoMoneda) {
        try {
            return MonedasEnum.valueOf(tipoMoneda);
        } catch (IllegalArgumentException | NullPointerException e) {
            String monedasValidas = Arrays.stream(MonedasEnum.values())
                    .map(MonedasEnum::name)
                    .collect(Collectors.joining(", "));
            throw new BadRequestException(
                    "Tipo de moneda inválido: '" + tipoMoneda + "'. " +
                            "Monedas aceptadas: " + monedasValidas);
        }
    }

    private EventoEntity resolverEvento() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return eventoRepository.findByTenantId(tenantId).orElse(null);
        }
        return null;
    }
}
