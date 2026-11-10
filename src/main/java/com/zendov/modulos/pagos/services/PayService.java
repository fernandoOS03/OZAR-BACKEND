package com.zendov.modulos.pagos.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ConflictException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.pagos.dtos.CuentaCobroResumenDTO;
import com.zendov.modulos.pagos.dtos.KpiCuentaCobroDTO;
import com.zendov.modulos.pagos.dtos.MovimientoArqueoDTO;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.ResumenArqueoDTO;
import com.zendov.modulos.pagos.dtos.TransaccionDTO;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.dtos.AnularAbonoRequestDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.CuentaCobroProjection;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import org.springframework.context.ApplicationEventPublisher;

import com.zendov.core.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import com.zendov.modulos.pagos.dtos.PricingRuleDTO;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PayService {

    private final TarifaConfigRepository tarifaConfigRepository;
    private final TarifaConfigService tarifaConfigService;
    private final AccountPayRepository accountPayRepository;
    private final TransaccionRepository transaccionRepository;
    private final ParticipantRepository participantRepository;
    private final ParticipantStateContextService participantStateContextService;
    private final EventoRepository eventoRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TarifaEvaluatorService tarifaEvaluatorService;
    private final FormPricingValidationService formPricingValidationService;
    private final com.zendov.modulos.reportes.services.ReportesService reportesService;
    private final CanalPagoService canalPagoService;

    @Cacheable(value = CacheConfig.TENANT_TARIFAS_CACHE, key = "T(com.zendov.core.multitenancy.TenantContext).getCurrentTenant()")
    public List<TarifaConfigEntity> obtenerTarifasTenant() {
        return tarifaConfigRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Page<CuentaCobroResumenDTO> listarCuentas(EstadoPagoEnum estadoPago, String search, Pageable pageable) {
        return listarCuentas(estadoPago, null, search, pageable);
    }

    @Transactional(readOnly = true)
    public Page<CuentaCobroResumenDTO> listarCuentas(EstadoPagoEnum estadoPago, Boolean sinTarifa, String search, Pageable pageable) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        String estadoPagoStr = estadoPago != null ? estadoPago.name() : null;
        Pageable effectivePageable = (pageable != null)
                ? org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : org.springframework.data.domain.PageRequest.of(0, 20);

        List<TarifaConfigEntity> todasTarifas = (tarifaConfigService != null)
                ? tarifaConfigService.obtenerTarifasTenant()
                : obtenerTarifasTenant();
        Map<String, Map<String, BigDecimal>> preciosPorTarifa = new HashMap<>();
        Map<String, BigDecimal> preciosBase = new HashMap<>();

        for (TarifaConfigEntity t : todasTarifas) {
            Map<String, BigDecimal> preciosStr = new HashMap<>();
            if (t.getPrecios() != null) {
                t.getPrecios().forEach((k, v) -> {
                    if (k != null && v != null) {
                        preciosStr.put(k.name(), v);
                    }
                });
            }
            if (t.getNombre() != null) {
                preciosPorTarifa.put(t.getNombre().trim().toLowerCase(), preciosStr);
            }
            if (t.isEsTarifaBase()) {
                preciosBase = preciosStr;
            }
        }

        final Map<String, BigDecimal> fallbackBase = preciosBase;

        return accountPayRepository.buscarResumenes(estadoPagoStr, sinTarifa, normalizedSearch, effectivePageable)
                .map(row -> {
                    String cat = row.getCategoriaTarifa();
                    Map<String, BigDecimal> disponibles = null;
                    if (cat != null) {
                        disponibles = preciosPorTarifa.get(cat.trim().toLowerCase());
                    }
                    if (disponibles == null || disponibles.isEmpty()) {
                        disponibles = fallbackBase;
                    }
                    if (disponibles == null || disponibles.isEmpty()) {
                        if (row.getCodigoMoneda() != null && row.getMontoObjetivo() != null) {
                            disponibles = Map.of(row.getCodigoMoneda(), row.getMontoObjetivo());
                        } else {
                            disponibles = Map.of();
                        }
                    }

                    return new CuentaCobroResumenDTO(
                            row.getCuentaPagoId(), row.getParticipanteId(), row.getDocumento(),
                            row.getNombreCompleto(), row.getCategoriaTarifa(), row.getCodigoMoneda(),
                            row.getMontoObjetivo(), row.getTotalAbonado(), row.getSaldoPendiente(),
                            row.getEstadoPago(), row.getFechaUltimoMovimiento(),
                            disponibles);
                });
    }

    @Transactional(readOnly = true)
    public List<KpiCuentaCobroDTO> obtenerKpisGlobales() {
        return accountPayRepository.obtenerKpisGlobales().stream()
                .map(row -> new KpiCuentaCobroDTO(
                        row.getCodigoMoneda(),
                        row.getTotalAsignado() != null ? row.getTotalAsignado() : BigDecimal.ZERO,
                        row.getTotalAbonado() != null ? row.getTotalAbonado() : BigDecimal.ZERO,
                        row.getSaldoPendiente() != null ? row.getSaldoPendiente() : BigDecimal.ZERO,
                        row.getTotalCuentas() != null ? row.getTotalCuentas() : 0L,
                        row.getSinTarifa() != null ? row.getSinTarifa() : 0L,
                        row.getPendiente() != null ? row.getPendiente() : 0L,
                        row.getParcial() != null ? row.getParcial() : 0L,
                        row.getCompletado() != null ? row.getCompletado() : 0L,
                        row.getExonerado() != null ? row.getExonerado() : 0L))
                .toList();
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

        TarifaConfigEntity tarifaBase = tarifaConfigRepository.findFirstByEsTarifaBaseTrue().orElse(null);
        boolean tieneTarifasPersonalizadas = tarifasActivas != null && tarifasActivas.stream().anyMatch(t -> !t.isEsTarifaBase());
        TarifaConfigEntity tarifaAplicable = null;

        if (tieneTarifasPersonalizadas) {
            tarifaAplicable = tarifaEvaluatorService.evaluarTarifa(participante, tarifasActivas);
        } else if (tarifaBase != null) {
            tarifaAplicable = tarifaBase;
        }
        if (tarifaAplicable == null) {
            throw new BadRequestException(
                    "El participante no cumple con las reglas de ninguna tarifa configurada.");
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

        BigDecimal totalAbonado = cuenta.getTotalAbonado() != null ? cuenta.getTotalAbonado() : BigDecimal.ZERO;
        boolean esPrimerAbono = totalAbonado.compareTo(BigDecimal.ZERO) == 0;
        MonedasEnum monedaEnviada = parsearMoneda(dto.tipoMoneda());

        if (esPrimerAbono) {
            TarifaConfigEntity tarifaAplicable = null;
            if (cuenta.getParticipante() != null) {
                List<TarifaConfigEntity> tarifasActivas = tarifaConfigRepository.buscarTarifasVigentes(LocalDate.now());
                TarifaConfigEntity tarifaBase = tarifaConfigRepository.findFirstByEsTarifaBaseTrue().orElse(null);
                boolean tieneTarifasPersonalizadas = tarifasActivas != null && tarifasActivas.stream().anyMatch(t -> !t.isEsTarifaBase());

                if (tieneTarifasPersonalizadas) {
                    tarifaAplicable = tarifaEvaluatorService.evaluarTarifa(cuenta.getParticipante(), tarifasActivas);
                } else if (tarifaBase != null) {
                    tarifaAplicable = tarifaBase;
                }
            }

            BigDecimal precioParaMoneda = null;
            if (tarifaAplicable != null && tarifaAplicable.getPrecios() != null && !tarifaAplicable.getPrecios().isEmpty()) {
                if (tarifaAplicable.getPrecios().containsKey(monedaEnviada)) {
                    precioParaMoneda = tarifaAplicable.getPrecios().get(monedaEnviada);
                }
            }

            if (precioParaMoneda == null) {
                if (cuenta.getCodigoMoneda() == monedaEnviada && cuenta.getTarifaEstimada() != null && cuenta.getTarifaEstimada().compareTo(BigDecimal.ZERO) > 0) {
                    precioParaMoneda = cuenta.getTarifaEstimada();
                } else if (cuenta.getTarifaCongelada() != null && cuenta.getTarifaCongelada().compareTo(BigDecimal.ZERO) > 0 && cuenta.getCodigoMoneda() == monedaEnviada) {
                    precioParaMoneda = cuenta.getTarifaCongelada();
                } else {
                    throw new BadRequestException("La tarifa no tiene un precio configurado para la moneda " + monedaEnviada.getNombre() + " (" + monedaEnviada.name() + ").");
                }
            }

            cuenta.setCodigoMoneda(monedaEnviada);
            cuenta.setTarifaEstimada(precioParaMoneda);
            cuenta.setTarifaCongelada(precioParaMoneda);
        } else {
            if (cuenta.getCodigoMoneda() == null) {
                throw new BadRequestException(
                        "Esta cuenta tiene abonos previos pero sin moneda registrada. " +
                                "Por favor, contacta al administrador del sistema (ID cuenta: " + cuenta.getId() + ").");
            }

            if (cuenta.getCodigoMoneda() != monedaEnviada) {
                throw new BadRequestException(
                        "Transacción rechazada. Esta cuenta está configurada para pagos exclusivamente en " +
                                cuenta.getCodigoMoneda().getNombre() + " (" + cuenta.getCodigoMoneda().name() + ").");
            }
        }

        BigDecimal tarifaObjetivo = cuenta.getTarifaCongelada() != null ? cuenta.getTarifaCongelada()
                : (cuenta.getTarifaEstimada() != null ? cuenta.getTarifaEstimada() : BigDecimal.ZERO);

        BigDecimal nuevoTotal = totalAbonado.add(dto.montoIngresado());

        // Regla estricta: No se permite ingresar un monto mayor al que debe pagar
        if (tarifaObjetivo.compareTo(BigDecimal.ZERO) > 0 && nuevoTotal.compareTo(tarifaObjetivo) > 0) {
            throw new UnprocessableEntityException("El abono excede el saldo permitido para la tarifa congelada");
        }

        CanalPagoEntity canal = null;
        if (dto.canalPagoId() != null) {
            canal = canalPagoService.resolverCanalActivo(dto.canalPagoId());
        }

        if (dto.nroOperacion() != null && !dto.nroOperacion().trim().isEmpty()) {
            if (canal != null && canal.getTipo() != TipoMetodoPago.EFECTIVO) {
                if (transaccionRepository.existsByCanalPagoIdAndNroOperacionIgnoreCaseAndEstado(
                        canal.getId(), dto.nroOperacion().trim(), EstadoTransaccionEnum.ACTIVA)) {
                    throw new ConflictException(
                            "El número de operación " + dto.nroOperacion().trim() + " ya fue registrado previamente en este canal de pago.");
                }
            }
        }

        TransaccionEntity transaccion = new TransaccionEntity();
        transaccion.setMonto(dto.montoIngresado());
        transaccion.setCodigoMoneda(monedaEnviada.name());
        transaccion.setTipo(TipoTransaccionEnum.ABONO);
        transaccion.setMetodoPago(dto.metodoPago());
        transaccion.setEntidadFinanciera(dto.entidadFinanciera());
        transaccion.setNumeroOperacion(dto.numeroOperacion());
        transaccion.setAccountPay(cuenta);

        if (canal != null) {
            transaccion.setCanalPago(canal);
        }

        transaccionRepository.save(transaccion);
        cuenta.setTotalAbonado(nuevoTotal);

        BigDecimal tarifaCongelada = cuenta.getTarifaCongelada() != null ? cuenta.getTarifaCongelada()
                : BigDecimal.ZERO;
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

    @Transactional
    public TransaccionDTO anularAbono(UUID transaccionId, AnularAbonoRequestDTO dto, UUID operadorId) {
        TransaccionEntity transaccion = transaccionRepository.findById(transaccionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transacción no encontrada para el ID: " + transaccionId));

        if (transaccion.getEstado() == EstadoTransaccionEnum.ANULADA) {
            throw new BadRequestException("La transacción ya se encuentra anulada.");
        }

        transaccion.setEstado(EstadoTransaccionEnum.ANULADA);
        String notaPrevia = transaccion.getNotas();
        String nuevaNota = "ANULADA: " + dto.motivo() + (notaPrevia != null && !notaPrevia.isBlank() ? " | " + notaPrevia : "");
        transaccion.setNotas(nuevaNota);
        transaccion = transaccionRepository.save(transaccion);

        AccountPayEntity cuenta = transaccion.getAccountPay();
        if (cuenta != null) {
            List<TransaccionEntity> transaccionesActivas = transaccionRepository
                    .findByAccountPayIdAndEstado(cuenta.getId(), EstadoTransaccionEnum.ACTIVA);

            BigDecimal nuevoTotal = transaccionesActivas.stream()
                    .map(TransaccionEntity::getMonto)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            cuenta.setTotalAbonado(nuevoTotal);

            ParticipantsEntity participante = cuenta.getParticipante();
            EventoEntity evento = resolverEvento();

            if (nuevoTotal.compareTo(BigDecimal.ZERO) == 0) {
                cuenta.setTarifaCongelada(null);
                cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
                if (participante != null) {
                    participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
                }
            } else {
                BigDecimal tarifaCongelada = cuenta.getTarifaCongelada() != null
                        ? cuenta.getTarifaCongelada()
                        : (cuenta.getTarifaEstimada() != null ? cuenta.getTarifaEstimada() : BigDecimal.ZERO);

                if (nuevoTotal.compareTo(tarifaCongelada) < 0) {
                    cuenta.setEstado(EstadoPagoEnum.PARCIAL);
                    if (participante != null) {
                        participante.setEstadoPago(EstadoPagoEnum.PARCIAL);
                    }
                } else {
                    cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
                    if (participante != null) {
                        participante.setEstadoPago(EstadoPagoEnum.COMPLETADO);
                    }
                }
            }

            if (evento != null && participante != null) {
                participantStateContextService.recalcularEstado(participante, evento);
            }

            accountPayRepository.save(cuenta);
            if (participante != null) {
                participantRepository.save(participante);
            }

            if (evento != null && reportesService != null) {
                reportesService.invalidarCacheEvento(evento.getId());
            }
        }

        return new TransaccionDTO(transaccion);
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

    @Transactional(readOnly = true)
    public PaginaMovimientosArqueoDTO obtenerMovimientosArqueo(
            UUID canalPagoId,
            EstadoTransaccionEnum estado,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String search,
            Pageable pageable) {
        return obtenerMovimientosArqueo(canalPagoId, null, estado, fechaDesde, fechaHasta, search, pageable);
    }

    @Transactional(readOnly = true)
    public PaginaMovimientosArqueoDTO obtenerMovimientosArqueo(
            UUID canalPagoId,
            String tipoCanal,
            EstadoTransaccionEnum estado,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String search,
            Pageable pageable) {
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();
        String estadoStr = estado != null ? estado.name() : null;
        String tipoCanalStr = (tipoCanal == null || tipoCanal.isBlank()) ? null : tipoCanal.trim();
        LocalDateTime inicio = fechaDesde != null ? fechaDesde.atStartOfDay() : null;
        LocalDateTime fin = fechaHasta != null ? fechaHasta.atTime(LocalTime.MAX) : null;
        Pageable effectivePageable = (pageable != null)
                ? org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())
                : org.springframework.data.domain.PageRequest.of(0, 20);

        Page<com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection> pageProy =
                transaccionRepository.buscarMovimientosProyeccion(
                        canalPagoId, tipoCanalStr, estadoStr, inicio, fin, normalizedSearch, effectivePageable);

        List<MovimientoArqueoDTO> contenido;
        long totalElements;
        int totalPages;
        int pageNumber;
        int pageSize;

        if (pageProy != null) {
            contenido = pageProy.getContent().stream()
                    .map(MovimientoArqueoDTO::new)
                    .toList();
            totalElements = pageProy.getTotalElements();
            totalPages = pageProy.getTotalPages();
            pageNumber = pageProy.getNumber();
            pageSize = pageProy.getSize();
        } else {
            Page<TransaccionEntity> page = transaccionRepository.buscarMovimientos(
                    canalPagoId, tipoCanalStr, estadoStr, inicio, fin, normalizedSearch, effectivePageable);
            contenido = (page != null)
                    ? page.getContent().stream().map(MovimientoArqueoDTO::new).toList()
                    : List.of();
            totalElements = page != null ? page.getTotalElements() : 0;
            totalPages = page != null ? page.getTotalPages() : 0;
            pageNumber = page != null ? page.getNumber() : 0;
            pageSize = page != null ? page.getSize() : 20;
        }

        List<com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection> agregados =
                transaccionRepository.obtenerResumenAgregado(
                        canalPagoId, tipoCanalStr, estadoStr, inicio, fin, normalizedSearch);

        ResumenArqueoDTO resumen;
        if (agregados != null && !agregados.isEmpty()) {
            long totalTransacciones = 0;
            long totalAbonosActivos = 0;
            long totalAnuladas = 0;
            Map<String, BigDecimal> totalNetoPorMoneda = new HashMap<>();
            Map<String, BigDecimal> totalPorCanal = new HashMap<>();
            Map<String, Long> operacionesPorCanal = new HashMap<>();
            Map<String, Map<String, BigDecimal>> totalPorCanalYMoneda = new HashMap<>();

            for (com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection agg : agregados) {
                long cant = agg.getCantidad() != null ? agg.getCantidad() : 0L;
                totalTransacciones += cant;

                if (agg.getEstado() == EstadoTransaccionEnum.ANULADA) {
                    totalAnuladas += cant;
                } else if (agg.getEstado() == EstadoTransaccionEnum.ACTIVA) {
                    if (agg.getTipo() == TipoTransaccionEnum.ABONO) {
                        totalAbonosActivos += cant;
                    }
                    String moneda = agg.getCodigoMoneda() != null && !agg.getCodigoMoneda().isBlank()
                            ? agg.getCodigoMoneda()
                            : "PEN";
                    BigDecimal monto = agg.getTotalMonto() != null ? agg.getTotalMonto() : BigDecimal.ZERO;
                    BigDecimal signo = (agg.getTipo() == TipoTransaccionEnum.DEVOLUCION) ? monto.negate() : monto;

                    totalNetoPorMoneda.merge(moneda, signo, BigDecimal::add);

                    String canal = agg.getNombreCanal() != null && !agg.getNombreCanal().isBlank()
                            ? agg.getNombreCanal()
                            : "Sin canal";
                    totalPorCanal.merge(canal, signo, BigDecimal::add);
                    operacionesPorCanal.merge(canal, cant, Long::sum);

                    totalPorCanalYMoneda
                            .computeIfAbsent(canal, k -> new HashMap<>())
                            .merge(moneda, signo, BigDecimal::add);
                }
            }
            resumen = new ResumenArqueoDTO(
                    totalTransacciones,
                    totalAbonosActivos,
                    totalAnuladas,
                    totalNetoPorMoneda,
                    totalPorCanal,
                    operacionesPorCanal,
                    totalPorCanalYMoneda
            );
        } else {
            List<TransaccionEntity> todos = transaccionRepository.buscarTodosMovimientos(
                    canalPagoId, tipoCanalStr, estadoStr, inicio, fin, normalizedSearch);
            if (todos == null) todos = List.of();

            long totalTransacciones = todos.size();
            long totalAbonosActivos = 0;
            long totalAnuladas = 0;
            Map<String, BigDecimal> totalNetoPorMoneda = new HashMap<>();
            Map<String, BigDecimal> totalPorCanal = new HashMap<>();
            Map<String, Long> operacionesPorCanal = new HashMap<>();
            Map<String, Map<String, BigDecimal>> totalPorCanalYMoneda = new HashMap<>();

            for (TransaccionEntity t : todos) {
                if (t.getEstado() == EstadoTransaccionEnum.ANULADA) {
                    totalAnuladas++;
                } else if (t.getEstado() == EstadoTransaccionEnum.ACTIVA) {
                    if (t.getTipo() == TipoTransaccionEnum.ABONO) {
                        totalAbonosActivos++;
                    }
                    String moneda = t.getCodigoMoneda();
                    if (moneda == null || moneda.isBlank()) {
                        moneda = (t.getAccountPay() != null && t.getAccountPay().getCodigoMoneda() != null)
                                ? t.getAccountPay().getCodigoMoneda().name()
                                : "PEN";
                    }
                    BigDecimal monto = t.getMonto() != null ? t.getMonto() : BigDecimal.ZERO;
                    BigDecimal signo = (t.getTipo() == TipoTransaccionEnum.DEVOLUCION) ? monto.negate() : monto;

                    totalNetoPorMoneda.merge(moneda, signo, BigDecimal::add);

                    String canal = (t.getCanalPago() != null && t.getCanalPago().getNombre() != null)
                            ? t.getCanalPago().getNombre()
                            : "Sin canal";
                    totalPorCanal.merge(canal, signo, BigDecimal::add);
                    operacionesPorCanal.merge(canal, 1L, Long::sum);

                    totalPorCanalYMoneda
                            .computeIfAbsent(canal, k -> new HashMap<>())
                            .merge(moneda, signo, BigDecimal::add);
                }
            }
            resumen = new ResumenArqueoDTO(
                    totalTransacciones,
                    totalAbonosActivos,
                    totalAnuladas,
                    totalNetoPorMoneda,
                    totalPorCanal,
                    operacionesPorCanal,
                    totalPorCanalYMoneda
            );
        }

        return new PaginaMovimientosArqueoDTO(
                contenido,
                pageNumber,
                pageSize,
                totalElements,
                totalPages,
                resumen
        );
    }

    @Transactional(readOnly = true)
    public byte[] exportarCuentasCSV(EstadoPagoEnum estadoPago, String search) {
        return exportarCuentasCSV(estadoPago, null, search);
    }

    @Transactional(readOnly = true)
    public byte[] exportarCuentasCSV(EstadoPagoEnum estadoPago, Boolean sinTarifa, String search) {
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();
        String estadoPagoStr = estadoPago != null ? estadoPago.name() : null;

        List<CuentaCobroProjection> cuentas = accountPayRepository.buscarTodosResumenes(estadoPagoStr, sinTarifa, normalizedSearch);

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("\"Documento\",\"Participante\",\"Categoría Tarifa\",\"Moneda\",\"Monto Objetivo\",\"Total Abonado\",\"Saldo Pendiente\",\"Estado Pago\",\"Último Movimiento\"\n");

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (CuentaCobroProjection c : cuentas) {
            String doc = c.getDocumento() != null ? c.getDocumento() : "";
            String participante = c.getNombreCompleto() != null ? c.getNombreCompleto() : "";
            String cat = c.getCategoriaTarifa() != null ? c.getCategoriaTarifa() : "Sin tarifa";
            String moneda = c.getCodigoMoneda() != null ? c.getCodigoMoneda() : "";
            String objetivo = c.getMontoObjetivo() != null ? c.getMontoObjetivo().setScale(2, RoundingMode.HALF_UP).toString() : "0.00";
            String abonado = c.getTotalAbonado() != null ? c.getTotalAbonado().setScale(2, RoundingMode.HALF_UP).toString() : "0.00";
            String saldo = c.getSaldoPendiente() != null ? c.getSaldoPendiente().setScale(2, RoundingMode.HALF_UP).toString() : "0.00";
            String estado = c.getEstadoPago() != null ? c.getEstadoPago().name() : "";
            String ultimoMov = c.getFechaUltimoMovimiento() != null ? c.getFechaUltimoMovimiento().format(dtf) : "";

            sb.append(escapeCsv(doc)).append(',')
              .append(escapeCsv(participante)).append(',')
              .append(escapeCsv(cat)).append(',')
              .append(escapeCsv(moneda)).append(',')
              .append(escapeCsv(objetivo)).append(',')
              .append(escapeCsv(abonado)).append(',')
              .append(escapeCsv(saldo)).append(',')
              .append(escapeCsv(estado)).append(',')
              .append(escapeCsv(ultimoMov)).append('\n');
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] exportarMovimientosCSV(
            UUID canalPagoId,
            EstadoTransaccionEnum estado,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String search) {
        return exportarMovimientosCSV(canalPagoId, null, estado, fechaDesde, fechaHasta, search);
    }

    @Transactional(readOnly = true)
    public byte[] exportarMovimientosCSV(
            UUID canalPagoId,
            String tipoCanal,
            EstadoTransaccionEnum estado,
            LocalDate fechaDesde,
            LocalDate fechaHasta,
            String search) {
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();
        String estadoStr = estado != null ? estado.name() : null;
        String tipoCanalStr = (tipoCanal == null || tipoCanal.isBlank()) ? null : tipoCanal.trim();
        LocalDateTime inicio = fechaDesde != null ? fechaDesde.atStartOfDay() : null;
        LocalDateTime fin = fechaHasta != null ? fechaHasta.atTime(LocalTime.MAX) : null;

        List<TransaccionEntity> transacciones = transaccionRepository.buscarTodosMovimientos(
                canalPagoId, tipoCanalStr, estadoStr, inicio, fin, normalizedSearch);

        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("\"Fecha Registro\",\"Participante\",\"Documento\",\"Método de Pago\",\"Canal / Banco\",\"Nro. Operación\",\"Moneda\",\"Monto\",\"Tipo\",\"Estado\",\"Notas\"\n");

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (TransaccionEntity t : transacciones) {
            String fecha = t.getFechaRegistro() != null ? t.getFechaRegistro().format(dtf) : "";
            String participante = (t.getAccountPay() != null && t.getAccountPay().getParticipante() != null && t.getAccountPay().getParticipante().getNombreCompleto() != null)
                    ? t.getAccountPay().getParticipante().getNombreCompleto()
                    : "";
            String documento = (t.getAccountPay() != null && t.getAccountPay().getParticipante() != null && t.getAccountPay().getParticipante().getNroDocumento() != null)
                    ? t.getAccountPay().getParticipante().getNroDocumento()
                    : "";
            String metodo = t.getMetodoPago() != null ? t.getMetodoPago().name() : "";
            String canalBanco = t.getCanalPago() != null ? t.getCanalPago().getNombre() : (t.getEntidadFinanciera() != null ? t.getEntidadFinanciera() : "");
            String nroOperacion = t.getNumeroOperacion() != null ? t.getNumeroOperacion() : "";
            String moneda = t.getCodigoMoneda() != null ? t.getCodigoMoneda() : "";
            String monto = t.getMonto() != null ? t.getMonto().setScale(2, RoundingMode.HALF_UP).toString() : "0.00";
            String tipo = t.getTipo() != null ? t.getTipo().name() : "";
            String estadoTrans = t.getEstado() != null ? t.getEstado().name() : "";
            String notas = t.getNotas() != null ? t.getNotas() : "";

            sb.append(escapeCsv(fecha)).append(',')
              .append(escapeCsv(participante)).append(',')
              .append(escapeCsv(documento)).append(',')
              .append(escapeCsv(metodo)).append(',')
              .append(escapeCsv(canalBanco)).append(',')
              .append(escapeCsv(nroOperacion)).append(',')
              .append(escapeCsv(moneda)).append(',')
              .append(escapeCsv(monto)).append(',')
              .append(escapeCsv(tipo)).append(',')
              .append(escapeCsv(estadoTrans)).append(',')
              .append(escapeCsv(notas)).append('\n');
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "\"\"";
        }
        String cleaned = value.replace("\r", " ").replace("\n", " ");
        // M-07: Mitigación de inyección de fórmulas CSV (CSV Formula Injection)
        if (!cleaned.isEmpty() && "=+-@\t".indexOf(cleaned.charAt(0)) >= 0) {
            cleaned = "'" + cleaned;
        }
        return "\"" + cleaned.replace("\"", "\"\"") + "\"";
    }
}
