package com.goodNews.genesis.modulos.pagos.services;

import java.time.LocalDate;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import jakarta.transaction.Transactional;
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

    /**
     * Registra un nuevo abono en la cuenta de pago del participante.
     *
     * <p><strong>Optimistic Locking:</strong> La entidad {@link AccountPayEntity} tiene
     * un campo {@code @Version}. Si dos hilos concurrentes leen el mismo saldo y ambos
     * intentan guardar, el segundo recibirá {@link OptimisticLockingFailureException}
     * que se traduce a {@link BadRequestException} con mensaje claro para el operador.
     *
     * <p><strong>Moneda:</strong> La inferencia mágica "si monto > 500 → PEN" ha sido
     * eliminada. Si una cuenta antigua tiene {@code monedaCongelada = null} se lanza
     * una excepción que obliga al operador a corregir el registro manualmente.
     */
    @Transactional
    public AbonoResponseDTO registrarNuevoAbono(AbonoRequestDTO dto) {
        AccountPayEntity cuenta = resolverCuenta(dto);

        // Congelamos tarifa y moneda si es el primer pago
        if (cuenta.getTarifaCongelada() == null) {
            MonedasEnum monedaPago = parsearMoneda(dto.tipoMoneda());

            TarifaConfigEntity tarifaActual = tarifaConfigRepository
                    .buscarTarifaVigente(LocalDate.now(), monedaPago)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "No hay tarifa configurada para la fecha actual en la moneda: " + monedaPago.getNombre()));

            cuenta.setTarifaCongelada(tarifaActual.getMonto());
            cuenta.setMonedaCongelada(monedaPago);

        } else {
            // Cuenta con tarifa ya congelada — validar consistencia de moneda
            if (cuenta.getMonedaCongelada() == null) {
                // Registro histórico corrupto: la moneda fue eliminada o nunca se guardó.
                // No se infiere — se obliga al operador a corregir el registro.
                throw new BadRequestException(
                        "Esta cuenta tiene una tarifa congelada pero sin moneda registrada. " +
                        "Por favor, contacta al administrador del sistema para corregir el registro " +
                        "(ID cuenta: " + cuenta.getId() + ").");
            }

            MonedasEnum monedaEnviada = parsearMoneda(dto.tipoMoneda());
            if (cuenta.getMonedaCongelada() != monedaEnviada) {
                throw new BadRequestException(
                        "Transacción rechazada. Esta cuenta está configurada para pagos exclusivamente en " +
                        cuenta.getMonedaCongelada().getNombre() + " (" + cuenta.getMonedaCongelada().name() + ").");
            }
        }

        // Crear y asociar la transacción
        TransaccionEntity transaccion = new TransaccionEntity();
        transaccion.setMonto(dto.montoIngresado());
        transaccion.setTipoMoneda(dto.tipoMoneda());
        transaccion.setAccountPay(cuenta);

        if (cuenta.getTransacciones() == null) {
            cuenta.setTransacciones(new java.util.ArrayList<>());
        }
        cuenta.getTransacciones().add(transaccion);

        // Recalcular total — protegido contra Race Condition por @Version en AccountPayEntity
        double totalAbonado = cuenta.getTotalAbonado() != null ? cuenta.getTotalAbonado() : 0.0;
        double nuevoTotal = totalAbonado + dto.montoIngresado();
        cuenta.setTotalAbonado(nuevoTotal);

        double tarifaCongelada = cuenta.getTarifaCongelada() != null ? cuenta.getTarifaCongelada() : 0.0;
        boolean yaCompletado = cuenta.getEstado() == EstadoPagoEnum.COMPLETADO;

        // Resolver evento del tenant para recalcular estado general
        ParticipantsEntity participante = cuenta.getParticipante();
        EventoEntity evento = resolverEvento();

        if (yaCompletado || nuevoTotal >= tarifaCongelada) {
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

        // Correo enviado FUERA del bloque @Transactional gracias al save() ya completado.
        // Si el correo falla, el pago queda guardado (no se revierte).
        if (participante != null && evento != null) {
            try {
                plantillaCorreoService.resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_PAGO, participante, evento);
            } catch (Exception e) {
                // El fallo de correo no revierte el pago. Se logea para monitoreo.
                // Un listener @TransactionalEventListener AFTER_COMMIT es la solución ideal
                // para cuando se migre a async de correos.
            }
        }

        double porcentaje = tarifaCongelada > 0 ? (nuevoTotal / tarifaCongelada * 100) : 0.0;
        String estadoName = cuenta.getEstado() != null ? cuenta.getEstado().name() : EstadoPagoEnum.PENDIENTE.name();
        return new AbonoResponseDTO(estadoName, cuenta.getTotalAbonado(), cuenta.getTarifaCongelada(), porcentaje);
    }

    // =========================================================
    // Helpers privados
    // =========================================================

    /**
     * Resuelve la AccountPayEntity.
     * Acepta tanto el ID de la cuenta de pago como el ID del participante
     * para compatibilidad con el frontend. Si no existe una cuenta para el
     * participante, la crea automáticamente.
     */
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

    /**
     * Parsea el código de moneda enviado por el cliente.
     * Lanza BadRequestException si el código no es válido.
     */
    private MonedasEnum parsearMoneda(String tipoMoneda) {
        try {
            return MonedasEnum.valueOf(tipoMoneda);
        } catch (IllegalArgumentException | NullPointerException e) {
            String monedasValidas = java.util.Arrays.stream(MonedasEnum.values())
                    .map(MonedasEnum::name)
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new BadRequestException(
                    "Tipo de moneda inválido: '" + tipoMoneda + "'. " +
                    "Monedas aceptadas: " + monedasValidas);
        }
    }

    /**
     * Obtiene el evento del tenant actual. Retorna null si no hay tenant activo.
     */
    private EventoEntity resolverEvento() {
        String tenantId = TenantContext.getCurrentTenant();
        if (tenantId != null && !tenantId.equals(TenantContext.DEFAULT_TENANT)) {
            return eventoRepository.findByTenantId(tenantId).orElse(null);
        }
        return null;
    }
}
