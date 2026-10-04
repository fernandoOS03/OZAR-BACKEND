package com.goodNews.genesis.modulos.pagos.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Collectors;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import com.goodNews.genesis.core.exceptions.BadRequestException;
import com.goodNews.genesis.core.exceptions.ResourceNotFoundException;
import com.goodNews.genesis.modulos.pagos.dtos.AbonoRequestDTO;
import com.goodNews.genesis.modulos.pagos.dtos.AbonoResponseDTO;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;
import com.goodNews.genesis.modulos.pagos.entities.TarifaConfigEntity;
import com.goodNews.genesis.modulos.pagos.entities.TransaccionEntity;
import com.goodNews.genesis.modulos.pagos.repositories.AccountPayRepository;
import com.goodNews.genesis.modulos.pagos.repositories.TarifaConfigRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.MonedasEnum;
import com.goodNews.genesis.modulos.pagos.entities.TipoTransaccionEnum;
import com.goodNews.genesis.shared.services.EstadoGeneralService;
import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;

@Service
@RequiredArgsConstructor
public class PayService {

    private final TarifaConfigRepository tarifaConfigRepository;
    private final AccountPayRepository accountPayRepository;
    private final ParticipantRepository participantRepository;
    private final EstadoGeneralService estadoGeneralService;
    private final EventoRepository eventoRepository;
    private final PlantillaCorreoService plantillaCorreoService;
    private final TarifaEvaluatorService tarifaEvaluatorService;

    @Transactional
    public AbonoResponseDTO registrarNuevoAbono(AbonoRequestDTO dto) {
        AccountPayEntity cuenta = resolverCuenta(dto);

        if (cuenta.getTarifaCongelada() == null) {
            MonedasEnum monedaPago = parsearMoneda(dto.tipoMoneda());
            
            String tenantId = TenantContext.getCurrentTenant();
            if (tenantId == null || tenantId.equals(TenantContext.DEFAULT_TENANT)) {
                throw new BadRequestException("No se ha definido el evento actual para calcular la tarifa");
            }

            java.util.List<TarifaConfigEntity> tarifasActivas = tarifaConfigRepository
                    .buscarTarifasVigentes(LocalDate.now());
                    
            if (tarifasActivas.isEmpty()) {
                throw new ResourceNotFoundException(
                        "No hay tarifas configuradas para la fecha actual");
            }
            
            TarifaConfigEntity tarifaAplicable = tarifaEvaluatorService.evaluarTarifa(cuenta.getParticipante(), tarifasActivas);
            
            if (tarifaAplicable == null) {
                throw new BadRequestException("El participante no cumple con las reglas de ninguna tarifa y no existe tarifa base configurada.");
            }

            BigDecimal montoTarifa = tarifaAplicable.getPrecios().get(monedaPago);
            if (montoTarifa == null) {
                throw new BadRequestException("La tarifa aplicable no tiene un precio configurado para la moneda: " + monedaPago.getNombre());
            }

            cuenta.setTarifaCongelada(montoTarifa);
            cuenta.setCodigoMoneda(monedaPago);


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

        if (cuenta.getTransacciones() == null) {
            cuenta.setTransacciones(new ArrayList<>());
        }
        cuenta.getTransacciones().add(transaccion);

        BigDecimal totalAbonado = cuenta.getTotalAbonado() != null ? cuenta.getTotalAbonado() : BigDecimal.ZERO;
        BigDecimal nuevoTotal = totalAbonado.add(dto.montoIngresado());
        cuenta.setTotalAbonado(nuevoTotal);

        BigDecimal tarifaCongelada = cuenta.getTarifaCongelada() != null ? cuenta.getTarifaCongelada() : BigDecimal.ZERO;
        boolean yaCompletado = cuenta.getEstado() == EstadoPagoEnum.COMPLETADO;

        ParticipantsEntity participante = cuenta.getParticipante();
        EventoEntity evento = resolverEvento();

        if (yaCompletado || nuevoTotal.compareTo(tarifaCongelada) >= 0) {
            cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.COMPLETADO);
                if (evento != null) {
                    estadoGeneralService.recalcularYNotificar(participante, evento);
                }
                participantRepository.save(participante);
            }
        } else {
            cuenta.setEstado(EstadoPagoEnum.PARCIAL);
            if (participante != null) {
                participante.setEstadoPago(EstadoPagoEnum.PARCIAL);
                if (evento != null) {
                    estadoGeneralService.recalcular(participante, evento);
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
            try {
                plantillaCorreoService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_PAGO, participante, evento);
            } catch (Exception e) {
            }
        }

        double porcentaje = tarifaCongelada.compareTo(BigDecimal.ZERO) > 0
                ? nuevoTotal.divide(tarifaCongelada, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)).doubleValue()
                : 0.0;
        String estadoName = cuenta.getEstado() != null ? cuenta.getEstado().name() : EstadoPagoEnum.PENDIENTE.name();
        return new AbonoResponseDTO(estadoName, cuenta.getTotalAbonado(), cuenta.getTarifaCongelada(), porcentaje);
    }

    private AccountPayEntity resolverCuenta(AbonoRequestDTO dto) {
        return accountPayRepository.findById(dto.cuentaId())
                .orElseGet(() -> {
                    ParticipantsEntity participante = participantRepository.findById(dto.cuentaId()).orElse(null);
                    if (participante != null) {
                        return accountPayRepository.findByParticipanteId(participante.getId())
                                .orElseGet(() -> {
                                    AccountPayEntity nueva = new AccountPayEntity();
                                    nueva.setParticipante(participante);
                                    return accountPayRepository.save(nueva);
                                });
                    }
                    throw new ResourceNotFoundException(
                            "Cuenta o Participante no encontrado con el ID: " + dto.cuentaId());
                });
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
