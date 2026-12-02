package com.zendov.modulos.pagos.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.zendov.modulos.pagos.dtos.AbonoResponseDTO;
import com.zendov.modulos.pagos.dtos.CuentaCobroResumenDTO;
import com.zendov.modulos.pagos.dtos.TarifaResponseDTO;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ConflictException;
import com.zendov.core.exceptions.ResourceNotFoundException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.AnularAbonoRequestDTO;
import com.zendov.modulos.pagos.dtos.KpiCuentaCobroDTO;
import com.zendov.modulos.pagos.dtos.PaginaMovimientosArqueoDTO;
import com.zendov.modulos.pagos.dtos.TransaccionDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.entities.TransaccionEntity;
import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.CuentaCobroProjection;
import com.zendov.modulos.pagos.repositories.KpiCuentaCobroProjection;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.pagos.services.CanalPagoService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.modulos.reportes.services.ReportesService;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.MetodoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;

@ExtendWith(MockitoExtension.class)
class PayServiceTest {

    private static final String TENANT = "evt_test";

    @Mock
    private TarifaConfigRepository tarifaConfigRepository;

    @Mock
    private AccountPayRepository accountPayRepository;

    @Mock
    private TransaccionRepository transaccionRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private TarifaEvaluatorService tarifaEvaluatorService;

    @Mock
    private ReportesService reportesService;

    @Mock
    private CanalPagoService canalPagoService;

    @Mock
    private TarifaConfigService tarifaConfigService;

    @InjectMocks
    private PayService payService;

    @AfterEach
    void limpiarTenant() {
        TenantContext.clear();
    }

    private AccountPayEntity cuentaConTarifaCongelada(Double tarifa, Double abonado, ParticipantsEntity participante) {
        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(tarifa));
        cuenta.setTotalAbonado(BigDecimal.valueOf(abonado));
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
        cuenta.setParticipante(participante);
        return cuenta;
    }

    private AbonoRequestDTO abono(UUID cuentaId, Double monto) {
        return new AbonoRequestDTO(
                cuentaId,
                BigDecimal.valueOf(monto),
                MonedasEnum.PEN,
                null,
                null,
                null);
    }

    @Test
    void abonoQueCompletaElPagoEnviaConfirmacionPago() {
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setTenantId(TENANT);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 100.0));

        verify(participantStateContextService).recalcularYNotificar(participante, evento);
        ArgumentCaptor<CorreoDisparadorEvent> eventCaptor = ArgumentCaptor.forClass(CorreoDisparadorEvent.class);
        verify(applicationEventPublisher).publishEvent(eventCaptor.capture());

        CorreoDisparadorEvent captured = eventCaptor.getValue();
        assertEquals(TipoDisparadorEnum.CONFIRMACION_PAGO, captured.getTipoDisparador());
        assertEquals(participante.getId(), captured.getParticipanteId());
        assertEquals(evento.getId(), captured.getEventoId());
        assertEquals(TENANT, captured.getTenantId());
    }

    @Test
    void abonoParcialEnviaConfirmacionPago() {
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setTenantId(TENANT);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 40.0));

        verify(participantStateContextService).recalcularEstado(participante, evento);
        ArgumentCaptor<CorreoDisparadorEvent> eventCaptor = ArgumentCaptor.forClass(CorreoDisparadorEvent.class);
        verify(applicationEventPublisher).publishEvent(eventCaptor.capture());

        CorreoDisparadorEvent captured = eventCaptor.getValue();
        assertEquals(TipoDisparadorEnum.CONFIRMACION_PAGO, captured.getTipoDisparador());
        assertEquals(participante.getId(), captured.getParticipanteId());
        assertEquals(evento.getId(), captured.getEventoId());
        assertEquals(TENANT, captured.getTenantId());
    }

    @Test
    void sinEventoResolubleNoEnviaCorreo() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 50.0));

        verify(applicationEventPublisher, never()).publishEvent(any());
    }

    @Test
    void primerAbonoCongelaTarifaEstimadaYActualizaResumen() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaEstimada(BigDecimal.valueOf(100));
        cuenta.setTotalAbonado(BigDecimal.ZERO);
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
        cuenta.setParticipante(participante);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 40.0));

        assertEquals(BigDecimal.valueOf(100), cuenta.getTarifaCongelada());
        assertEquals(0, BigDecimal.valueOf(40).compareTo(cuenta.getTotalAbonado()));
        assertEquals(EstadoPagoEnum.PARCIAL, cuenta.getEstado());
        verify(transaccionRepository).save(any());
    }

    @Test
    void primerAbonoPermiteSeleccionarMonedaYCongelaTarifaSegunMoneda() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaEstimada(BigDecimal.valueOf(300));
        cuenta.setTotalAbonado(BigDecimal.ZERO);
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);
        cuenta.setParticipante(participante);

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setPrecios(Map.of(
                MonedasEnum.PEN, BigDecimal.valueOf(300),
                MonedasEnum.USD, BigDecimal.valueOf(100)));

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(tarifaConfigRepository.buscarTarifasVigentes(any())).thenReturn(List.of(tarifa));
        when(tarifaEvaluatorService.evaluarTarifa(eq(participante), anyList())).thenReturn(tarifa);

        AbonoRequestDTO abonoUsd = new AbonoRequestDTO(
                cuenta.getId(),
                BigDecimal.valueOf(50.0),
                MonedasEnum.USD,
                null,
                null,
                null,
                null);

        payService.registrarNuevoAbono(abonoUsd);

        assertEquals(MonedasEnum.USD, cuenta.getCodigoMoneda());
        assertEquals(BigDecimal.valueOf(100), cuenta.getTarifaCongelada());
        assertEquals(BigDecimal.valueOf(100), cuenta.getTarifaEstimada());
        assertEquals(0, BigDecimal.valueOf(50).compareTo(cuenta.getTotalAbonado()));
    }

    @Test
    void abonoPosteriorEnMonedaDistintaEsRechazado() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(100));
        cuenta.setTarifaEstimada(BigDecimal.valueOf(100));
        cuenta.setTotalAbonado(BigDecimal.valueOf(50));
        cuenta.setCodigoMoneda(MonedasEnum.USD);
        cuenta.setEstado(EstadoPagoEnum.PARCIAL);
        cuenta.setParticipante(participante);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));

        AbonoRequestDTO abonoPen = new AbonoRequestDTO(
                cuenta.getId(),
                BigDecimal.valueOf(20.0),
                MonedasEnum.PEN,
                null,
                null,
                null,
                null);

        assertThrows(BadRequestException.class, () -> payService.registrarNuevoAbono(abonoPen));
    }

    @Test
    void abonoConNumeroOperacionDuplicadoEnCanalNoEfectivoEsRechazado() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(100));
        cuenta.setTarifaEstimada(BigDecimal.valueOf(100));
        cuenta.setTotalAbonado(BigDecimal.valueOf(0));
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);

        UUID canalId = UUID.randomUUID();
        CanalPagoEntity canal = CanalPagoEntity.builder()
                .id(canalId)
                .tipo(com.zendov.modulos.pagos.enums.TipoMetodoPago.TRANSFERENCIA_BANCARIA)
                .nombre("BCP")
                .activo(true)
                .build();

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(canalPagoService.resolverCanalActivo(canalId)).thenReturn(canal);
        when(transaccionRepository.existsByCanalPagoIdAndNroOperacionIgnoreCaseAndEstado(
                canalId, "OP-123456", EstadoTransaccionEnum.ACTIVA)).thenReturn(true);

        AbonoRequestDTO abono = new AbonoRequestDTO(
                cuenta.getId(),
                BigDecimal.valueOf(50.0),
                MonedasEnum.PEN,
                null,
                null,
                "OP-123456",
                canalId);

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> payService.registrarNuevoAbono(abono));
        assertEquals("El número de operación OP-123456 ya fue registrado previamente en este canal de pago.", ex.getMessage());
    }

    @Test
    void abonoQueSuperaLimiteFisicoSeRechazaAntesDePersistir() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 100.0, participante);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));

        assertThrows(UnprocessableEntityException.class,
                () -> payService.registrarNuevoAbono(abono(cuenta.getId(), 2.0)));
        verify(transaccionRepository, never()).save(any());
    }

    @Test
    void obtenerKpisGlobalesMapeaCorrectamenteLosDatos() {
        KpiCuentaCobroProjection kpi = org.mockito.Mockito.mock(KpiCuentaCobroProjection.class);
        when(kpi.getCodigoMoneda()).thenReturn("USD");
        when(kpi.getTotalAsignado()).thenReturn(new BigDecimal("1500.00"));
        when(kpi.getTotalAbonado()).thenReturn(new BigDecimal("500.00"));
        when(kpi.getSaldoPendiente()).thenReturn(new BigDecimal("1000.00"));
        when(kpi.getTotalCuentas()).thenReturn(10L);
        when(kpi.getSinTarifa()).thenReturn(2L);

        when(accountPayRepository.obtenerKpisGlobales()).thenReturn(List.of(kpi));

        List<KpiCuentaCobroDTO> resultado = payService.obtenerKpisGlobales();

        assertEquals(1, resultado.size());
        KpiCuentaCobroDTO dto = resultado.get(0);
        assertEquals("USD", dto.codigoMoneda());
        assertEquals(new BigDecimal("1500.00"), dto.totalAsignado());
        assertEquals(new BigDecimal("500.00"), dto.totalAbonado());
        assertEquals(new BigDecimal("1000.00"), dto.saldoPendiente());
        assertEquals(10L, dto.totalCuentas());
        assertEquals(2L, dto.sinTarifa());
    }

    @Test
    void anularAbonoConOtrosAbonosRestantesVuelveAParcialYMantieneTarifaCongelada() {
        TenantContext.setCurrentTenant(TENANT);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());

        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(100.0));
        cuenta.setTotalAbonado(BigDecimal.valueOf(100.0));
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
        cuenta.setParticipante(participante);

        TransaccionEntity t1 = new TransaccionEntity();
        t1.setId(UUID.randomUUID());
        t1.setMonto(BigDecimal.valueOf(40.0));
        t1.setEstado(EstadoTransaccionEnum.ACTIVA);
        t1.setNotas("Abono 1");
        t1.setAccountPay(cuenta);

        TransaccionEntity t2 = new TransaccionEntity();
        t2.setId(UUID.randomUUID());
        t2.setMonto(BigDecimal.valueOf(60.0));
        t2.setEstado(EstadoTransaccionEnum.ACTIVA);
        t2.setNotas("Abono 2");
        t2.setAccountPay(cuenta);

        when(transaccionRepository.findById(t1.getId())).thenReturn(Optional.of(t1));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByAccountPayIdAndEstado(cuenta.getId(), EstadoTransaccionEnum.ACTIVA))
                .thenReturn(List.of(t2));
        when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AnularAbonoRequestDTO dto = new AnularAbonoRequestDTO("Error de digitación");
        UUID operadorId = UUID.randomUUID();

        TransaccionDTO resultado = payService.anularAbono(t1.getId(), dto, operadorId);

        assertEquals(EstadoTransaccionEnum.ANULADA, resultado.estado());
        assertEquals(EstadoTransaccionEnum.ANULADA, t1.getEstado());
        assertEquals("ANULADA: Error de digitación | Abono 1", t1.getNotas());
        assertEquals(BigDecimal.valueOf(60.0), cuenta.getTotalAbonado());
        assertEquals(BigDecimal.valueOf(100.0), cuenta.getTarifaCongelada());
        assertEquals(EstadoPagoEnum.PARCIAL, cuenta.getEstado());
        assertEquals(EstadoPagoEnum.PARCIAL, participante.getEstadoPago());

        verify(accountPayRepository).findByIdForUpdate(cuenta.getId());
        verify(participantStateContextService).recalcularEstado(participante, evento);
        verify(participantRepository).save(participante);
        verify(accountPayRepository).save(cuenta);
        verify(reportesService).invalidarCacheEvento(evento.getId());
    }

    @Test
    void anularUnicoAbonoVuelveAPendienteDesbloqueaTarifaCongeladaYTotalCero() {
        TenantContext.setCurrentTenant(TENANT);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());

        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(150.0));
        cuenta.setTotalAbonado(BigDecimal.valueOf(150.0));
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
        cuenta.setParticipante(participante);

        TransaccionEntity t1 = new TransaccionEntity();
        t1.setId(UUID.randomUUID());
        t1.setMonto(BigDecimal.valueOf(150.0));
        t1.setEstado(EstadoTransaccionEnum.ACTIVA);
        t1.setNotas(null);
        t1.setAccountPay(cuenta);

        when(transaccionRepository.findById(t1.getId())).thenReturn(Optional.of(t1));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByAccountPayIdAndEstado(cuenta.getId(), EstadoTransaccionEnum.ACTIVA))
                .thenReturn(List.of());
        when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AnularAbonoRequestDTO dto = new AnularAbonoRequestDTO("Cliente canceló registro");
        UUID operadorId = UUID.randomUUID();

        TransaccionDTO resultado = payService.anularAbono(t1.getId(), dto, operadorId);

        assertEquals(EstadoTransaccionEnum.ANULADA, resultado.estado());
        assertEquals(EstadoTransaccionEnum.ANULADA, t1.getEstado());
        assertEquals("ANULADA: Cliente canceló registro", t1.getNotas());
        assertEquals(BigDecimal.ZERO, cuenta.getTotalAbonado());
        assertNull(cuenta.getTarifaCongelada());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuenta.getEstado());
        assertEquals(EstadoPagoEnum.PENDIENTE, participante.getEstadoPago());

        verify(accountPayRepository).findByIdForUpdate(cuenta.getId());
        verify(participantStateContextService).recalcularEstado(participante, evento);
        verify(participantRepository).save(participante);
        verify(accountPayRepository).save(cuenta);
        verify(reportesService).invalidarCacheEvento(evento.getId());
    }

    @Test
    void registrarNuevoAbonoResuelvePorParticipanteIdForUpdateCuandoNoCoincideCuentaId() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);

        when(accountPayRepository.findByIdForUpdate(participante.getId())).thenReturn(Optional.empty());
        when(accountPayRepository.findByParticipanteIdForUpdate(participante.getId())).thenReturn(Optional.of(cuenta));

        payService.registrarNuevoAbono(abono(participante.getId(), 30.0));

        verify(accountPayRepository).findByIdForUpdate(participante.getId());
        verify(accountPayRepository).findByParticipanteIdForUpdate(participante.getId());
        verify(accountPayRepository).save(cuenta);
    }

    @Test
    void anularTransaccionYaAnuladaLanzaBadRequestException() {
        UUID transaccionId = UUID.randomUUID();
        TransaccionEntity t = new TransaccionEntity();
        t.setId(transaccionId);
        t.setEstado(EstadoTransaccionEnum.ANULADA);

        when(transaccionRepository.findById(transaccionId)).thenReturn(Optional.of(t));

        AnularAbonoRequestDTO dto = new AnularAbonoRequestDTO("Intento duplicado");
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> payService.anularAbono(transaccionId, dto, UUID.randomUUID()));

        assertEquals("La transacción ya se encuentra anulada.", ex.getMessage());
        verify(transaccionRepository, never()).save(any());
        verify(accountPayRepository, never()).save(any());
    }

    @Test
    void anularTransaccionInexistenteLanzaResourceNotFoundException() {
        UUID transaccionId = UUID.randomUUID();
        when(transaccionRepository.findById(transaccionId)).thenReturn(Optional.empty());

        AnularAbonoRequestDTO dto = new AnularAbonoRequestDTO("No existe");
        assertThrows(ResourceNotFoundException.class,
                () -> payService.anularAbono(transaccionId, dto, UUID.randomUUID()));
    }

    @Test
    void obtenerMovimientosArqueo_calculaResumenCorrectamente() {
        CanalPagoEntity canalBcp = CanalPagoEntity.builder()
                .id(UUID.randomUUID())
                .nombre("BCP Soles")
                .build();

        TransaccionEntity t1 = new TransaccionEntity();
        t1.setId(UUID.randomUUID());
        t1.setMonto(new BigDecimal("100.00"));
        t1.setCodigoMoneda("PEN");
        t1.setTipo(TipoTransaccionEnum.ABONO);
        t1.setEstado(EstadoTransaccionEnum.ACTIVA);
        t1.setCanalPago(canalBcp);
        t1.setFechaRegistro(LocalDateTime.now());

        TransaccionEntity t2 = new TransaccionEntity();
        t2.setId(UUID.randomUUID());
        t2.setMonto(new BigDecimal("50.00"));
        t2.setCodigoMoneda("USD");
        t2.setTipo(TipoTransaccionEnum.ABONO);
        t2.setEstado(EstadoTransaccionEnum.ACTIVA);
        t2.setFechaRegistro(LocalDateTime.now());

        TransaccionEntity t3 = new TransaccionEntity();
        t3.setId(UUID.randomUUID());
        t3.setMonto(new BigDecimal("30.00"));
        t3.setCodigoMoneda("PEN");
        t3.setTipo(TipoTransaccionEnum.ABONO);
        t3.setEstado(EstadoTransaccionEnum.ANULADA);
        t3.setFechaRegistro(LocalDateTime.now());

        com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection agg1 =
                mock(com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection.class);
        when(agg1.getCantidad()).thenReturn(1L);
        when(agg1.getEstado()).thenReturn(EstadoTransaccionEnum.ACTIVA);
        when(agg1.getTipo()).thenReturn(TipoTransaccionEnum.ABONO);
        when(agg1.getCodigoMoneda()).thenReturn("PEN");
        when(agg1.getTotalMonto()).thenReturn(new BigDecimal("100.00"));
        when(agg1.getNombreCanal()).thenReturn("BCP Soles");

        com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection agg2 =
                mock(com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection.class);
        when(agg2.getCantidad()).thenReturn(1L);
        when(agg2.getEstado()).thenReturn(EstadoTransaccionEnum.ACTIVA);
        when(agg2.getTipo()).thenReturn(TipoTransaccionEnum.ABONO);
        when(agg2.getCodigoMoneda()).thenReturn("USD");
        when(agg2.getTotalMonto()).thenReturn(new BigDecimal("50.00"));
        when(agg2.getNombreCanal()).thenReturn("Sin canal");

        com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection agg3 =
                mock(com.zendov.modulos.pagos.repositories.ResumenArqueoAgregadoProjection.class);
        when(agg3.getCantidad()).thenReturn(1L);
        when(agg3.getEstado()).thenReturn(EstadoTransaccionEnum.ANULADA);

        when(transaccionRepository.obtenerResumenAgregado(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(agg1, agg2, agg3));

        com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection proj1 =
                mock(com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection.class);
        when(proj1.getTransaccionId()).thenReturn(t1.getId());
        when(proj1.getMonto()).thenReturn(t1.getMonto());
        when(proj1.getCodigoMoneda()).thenReturn(t1.getCodigoMoneda());
        when(proj1.getTipo()).thenReturn(t1.getTipo());
        when(proj1.getEstado()).thenReturn(t1.getEstado());
        when(proj1.getFechaRegistro()).thenReturn(t1.getFechaRegistro());

        com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection proj2 =
                mock(com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection.class);
        when(proj2.getTransaccionId()).thenReturn(t2.getId());
        when(proj2.getMonto()).thenReturn(t2.getMonto());
        when(proj2.getCodigoMoneda()).thenReturn(t2.getCodigoMoneda());
        when(proj2.getTipo()).thenReturn(t2.getTipo());
        when(proj2.getEstado()).thenReturn(t2.getEstado());
        when(proj2.getFechaRegistro()).thenReturn(t2.getFechaRegistro());

        when(transaccionRepository.buscarMovimientosProyeccion(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(proj1, proj2), PageRequest.of(0, 20), 2));

        PaginaMovimientosArqueoDTO resultado = payService.obtenerMovimientosArqueo(
                null, null, LocalDate.now().minusDays(1), LocalDate.now(), null, PageRequest.of(0, 20));

        assertNotNull(resultado);
        assertEquals(2, resultado.contenido().size());
        assertEquals(3, resultado.resumen().totalTransacciones());
        assertEquals(2, resultado.resumen().totalAbonosActivos());
        assertEquals(1, resultado.resumen().totalAnuladas());
        assertEquals(new BigDecimal("100.00"), resultado.resumen().totalNetoPorMoneda().get("PEN"));
        assertEquals(new BigDecimal("50.00"), resultado.resumen().totalNetoPorMoneda().get("USD"));
        assertEquals(new BigDecimal("100.00"), resultado.resumen().totalPorCanal().get("BCP Soles"));
        assertEquals(new BigDecimal("50.00"), resultado.resumen().totalPorCanal().get("Sin canal"));
    }

    @Test
    void exportarCuentasCSV_generaCsvValidoConBOM() {
        CuentaCobroProjection row = mock(CuentaCobroProjection.class);
        when(row.getDocumento()).thenReturn("77889900");
        when(row.getNombreCompleto()).thenReturn("Maria Garcia");
        when(row.getCategoriaTarifa()).thenReturn("General");
        when(row.getCodigoMoneda()).thenReturn("PEN");
        when(row.getMontoObjetivo()).thenReturn(new BigDecimal("300.00"));
        when(row.getTotalAbonado()).thenReturn(new BigDecimal("100.00"));
        when(row.getSaldoPendiente()).thenReturn(new BigDecimal("200.00"));
        when(row.getEstadoPago()).thenReturn(EstadoPagoEnum.PARCIAL);
        when(row.getFechaUltimoMovimiento()).thenReturn(LocalDateTime.of(2026, 3, 1, 14, 30, 0));

        when(accountPayRepository.buscarTodosResumenes(any(), any(), any())).thenReturn(List.of(row));

        byte[] csvBytes = payService.exportarCuentasCSV(null, null);

        assertNotNull(csvBytes);
        String csvString = new String(csvBytes, StandardCharsets.UTF_8);

        assertTrue(csvString.startsWith("\uFEFF"));
        assertTrue(csvString.contains("\"Documento\",\"Participante\",\"Categoría Tarifa\",\"Moneda\",\"Monto Objetivo\",\"Total Abonado\",\"Saldo Pendiente\",\"Estado Pago\",\"Último Movimiento\""));
        assertTrue(csvString.contains("\"77889900\",\"Maria Garcia\",\"General\",\"PEN\",\"300.00\",\"100.00\",\"200.00\",\"PARCIAL\",\"2026-03-01 14:30:00\""));
    }

    @Test
    void exportarMovimientosCSV_generaCsvValidoConBOM() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setRespuestasDinamicas(Map.of(
                "nroDocumento", "44556677",
                "nombres", "Carlos",
                "apellidos", "Lopez"
        ));

        com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection proj =
                mock(com.zendov.modulos.pagos.repositories.MovimientoArqueoProjection.class);
        when(proj.getFechaRegistro()).thenReturn(LocalDateTime.of(2026, 3, 2, 9, 15, 0));
        when(proj.getParticipanteNombreCompleto()).thenReturn("Carlos Lopez");
        when(proj.getParticipanteDocumento()).thenReturn("44556677");
        when(proj.getMetodoPago()).thenReturn(MetodoPagoEnum.TRANSFERENCIA_BANCARIA);
        when(proj.getNombreCanalPago()).thenReturn("BCP Dolares");
        when(proj.getNumeroOperacion()).thenReturn("OP-998877");
        when(proj.getCodigoMoneda()).thenReturn("USD");
        when(proj.getMonto()).thenReturn(new BigDecimal("75.50"));
        when(proj.getTipo()).thenReturn(TipoTransaccionEnum.ABONO);
        when(proj.getEstado()).thenReturn(EstadoTransaccionEnum.ACTIVA);
        when(proj.getNotas()).thenReturn("Depósito confirmado");

        when(transaccionRepository.buscarMovimientosProyeccion(any(), any(), any(), any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(proj)));

        byte[] csvBytes = payService.exportarMovimientosCSV(null, null, null, null, null);

        assertNotNull(csvBytes);
        String csvString = new String(csvBytes, StandardCharsets.UTF_8);

        assertTrue(csvString.startsWith("\uFEFF"));
        assertTrue(csvString.contains("\"Fecha Registro\",\"Participante\",\"Documento\",\"Método de Pago\",\"Canal / Banco\",\"Nro. Operación\",\"Moneda\",\"Monto\",\"Tipo\",\"Estado\",\"Notas\""));
        assertTrue(csvString.contains("\"2026-03-02 09:15:00\",\"Carlos Lopez\",\"44556677\",\"TRANSFERENCIA_BANCARIA\",\"BCP Dolares\",\"OP-998877\",\"USD\",\"75.50\",\"ABONO\",\"ACTIVA\",\"Depósito confirmado\""));
    }

    @Test
    void listarCuentas_conSinTarifaTrue_consultaRepositorioConParametrosCorrectos() {
        CuentaCobroProjection row = mock(CuentaCobroProjection.class);
        when(row.getDocumento()).thenReturn("12345678");
        when(row.getNombreCompleto()).thenReturn("Juan Perez");
        when(row.getCategoriaTarifa()).thenReturn(null);
        when(row.getCodigoMoneda()).thenReturn("USD");
        when(row.getMontoObjetivo()).thenReturn(null);
        when(row.getTotalAbonado()).thenReturn(BigDecimal.ZERO);
        when(row.getSaldoPendiente()).thenReturn(BigDecimal.ZERO);
        when(row.getEstadoPago()).thenReturn(EstadoPagoEnum.PENDIENTE);
        when(row.getFechaUltimoMovimiento()).thenReturn(null);

        Page<CuentaCobroProjection> pageMock = new PageImpl<>(List.of(row));
        when(accountPayRepository.buscarResumenes(eq(null), eq(true), eq(null), any(Pageable.class)))
                .thenReturn(pageMock);

        Page<CuentaCobroResumenDTO> result = payService.listarCuentas(null, true, null, PageRequest.of(0, 10));

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("Juan Perez", result.getContent().get(0).nombreCompleto());
        verify(accountPayRepository).buscarResumenes(eq(null), eq(true), eq(null), any(Pageable.class));
    }

    @Test
    void listarCuentas_conEstadoPago_consultaRepositorioConParametrosCorrectos() {
        CuentaCobroProjection row = mock(CuentaCobroProjection.class);
        when(row.getDocumento()).thenReturn("87654321");
        when(row.getNombreCompleto()).thenReturn("Ana Gomez");
        when(row.getCategoriaTarifa()).thenReturn("General");
        when(row.getCodigoMoneda()).thenReturn("PEN");
        when(row.getMontoObjetivo()).thenReturn(new BigDecimal("100.00"));
        when(row.getTotalAbonado()).thenReturn(new BigDecimal("100.00"));
        when(row.getSaldoPendiente()).thenReturn(BigDecimal.ZERO);
        when(row.getEstadoPago()).thenReturn(EstadoPagoEnum.COMPLETADO);
        when(row.getFechaUltimoMovimiento()).thenReturn(null);

        Page<CuentaCobroProjection> pageMock = new PageImpl<>(List.of(row));
        when(accountPayRepository.buscarResumenes(eq("COMPLETADO"), eq(null), eq("Ana"), any(Pageable.class)))
                .thenReturn(pageMock);

        Page<CuentaCobroResumenDTO> result = payService.listarCuentas(EstadoPagoEnum.COMPLETADO, null, "Ana", PageRequest.of(0, 10));

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("Ana Gomez", result.getContent().get(0).nombreCompleto());
        verify(accountPayRepository).buscarResumenes(eq("COMPLETADO"), eq(null), eq("Ana"), any(Pageable.class));
    }

    @Test
    // "[M-07] exportarCuentasCSV neutraliza inyeccin de frmulas (=, +, -, @, tab) en celdas")
    void exportarCuentasCSV_neutralizaInyeccionDeFormulas() {
        CuentaCobroProjection row = mock(CuentaCobroProjection.class);
        when(row.getDocumento()).thenReturn("=1+1");
        when(row.getNombreCompleto()).thenReturn("+HYPERLINK(\"https://evil.com\")");
        when(row.getCategoriaTarifa()).thenReturn("-CMD|' /C calc'!A0");
        when(row.getCodigoMoneda()).thenReturn("@SUM(1,1)");
        when(row.getMontoObjetivo()).thenReturn(new BigDecimal("100.00"));
        when(row.getTotalAbonado()).thenReturn(new BigDecimal("100.00"));
        when(row.getSaldoPendiente()).thenReturn(BigDecimal.ZERO);
        when(row.getEstadoPago()).thenReturn(EstadoPagoEnum.COMPLETADO);
        when(row.getFechaUltimoMovimiento()).thenReturn(null);

        when(accountPayRepository.buscarTodosResumenes(any(), any(), any())).thenReturn(List.of(row));

        byte[] csvBytes = payService.exportarCuentasCSV(null, null);

        assertNotNull(csvBytes);
        String csvString = new String(csvBytes, StandardCharsets.UTF_8);

        assertTrue(csvString.contains("\"'=1+1\""), "El documento con '=' debe ser neutralizado con comilla simple");
        assertTrue(csvString.contains("\"'+HYPERLINK(\"\"https://evil.com\"\")\""), "La frmula HYPERLINK debe ser neutralizada");
        assertTrue(csvString.contains("\"'-CMD|' /C calc'!A0\""), "El payload de comando con '-' debe ser neutralizado");
        assertTrue(csvString.contains("\"'@SUM(1,1)\""), "El payload con '@' debe ser neutralizado");
    }

    @Test
    void registrarNuevoAbono_cuentaExoneradaOCompletada_rechazaConBadRequest() {
        UUID cuentaId = UUID.randomUUID();
        AccountPayEntity cuentaExonerada = new AccountPayEntity();
        cuentaExonerada.setId(cuentaId);
        cuentaExonerada.setEstado(EstadoPagoEnum.EXONERADO);
        cuentaExonerada.setTotalAbonado(BigDecimal.ZERO);

        when(accountPayRepository.findByIdForUpdate(cuentaId)).thenReturn(Optional.of(cuentaExonerada));

        AbonoRequestDTO dto = new AbonoRequestDTO(
                cuentaId, new BigDecimal("50.00"), MonedasEnum.PEN,
                MetodoPagoEnum.EFECTIVO, null, null, null);

        assertThrows(BadRequestException.class, () -> payService.registrarNuevoAbono(dto));

        cuentaExonerada.setEstado(EstadoPagoEnum.COMPLETADO);
        assertThrows(BadRequestException.class, () -> payService.registrarNuevoAbono(dto));
        verify(transaccionRepository, never()).save(any());
    }

    @Test
    void anularAbono_bloqueaCuentaAntesDeTransaccionYRestaDevoluciones() {
        UUID cuentaId = UUID.randomUUID();
        UUID transaccionId = UUID.randomUUID();
        UUID operadorId = UUID.randomUUID();

        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(cuentaId);
        cuenta.setTarifaCongelada(new BigDecimal("100.00"));
        cuenta.setTotalAbonado(new BigDecimal("100.00"));
        cuenta.setEstado(EstadoPagoEnum.COMPLETADO);

        TransaccionEntity abonoAnular = new TransaccionEntity();
        abonoAnular.setId(transaccionId);
        abonoAnular.setAccountPay(cuenta);
        abonoAnular.setMonto(new BigDecimal("20.00"));
        abonoAnular.setTipo(TipoTransaccionEnum.ABONO);
        abonoAnular.setEstado(EstadoTransaccionEnum.ACTIVA);

        TransaccionEntity abonoActivo = new TransaccionEntity();
        abonoActivo.setMonto(new BigDecimal("80.00"));
        abonoActivo.setTipo(TipoTransaccionEnum.ABONO);
        abonoActivo.setEstado(EstadoTransaccionEnum.ACTIVA);

        TransaccionEntity devolucionActiva = new TransaccionEntity();
        devolucionActiva.setMonto(new BigDecimal("15.00"));
        devolucionActiva.setTipo(TipoTransaccionEnum.DEVOLUCION);
        devolucionActiva.setEstado(EstadoTransaccionEnum.ACTIVA);

        when(transaccionRepository.findById(transaccionId)).thenReturn(Optional.of(abonoAnular));
        when(accountPayRepository.findByIdForUpdate(cuentaId)).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByIdForUpdate(transaccionId)).thenReturn(Optional.of(abonoAnular));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(transaccionRepository.findByAccountPayIdAndEstado(cuentaId, EstadoTransaccionEnum.ACTIVA))
                .thenReturn(List.of(abonoActivo, devolucionActiva));

        payService.anularAbono(transaccionId, new AnularAbonoRequestDTO("Duplicado"), operadorId);

        var order = org.mockito.Mockito.inOrder(accountPayRepository, transaccionRepository);
        order.verify(accountPayRepository).findByIdForUpdate(cuentaId);
        order.verify(transaccionRepository).findByIdForUpdate(transaccionId);

        assertEquals(new BigDecimal("65.00"), cuenta.getTotalAbonado());
        assertEquals(EstadoPagoEnum.PARCIAL, cuenta.getEstado());
    }

    @Test
    void registrarNuevoAbono_difiereInvalidacionCacheHastaAfterCommitYRetornaEstadoTipado() {
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setTenantId(TENANT);

        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        TransactionSynchronizationManager.initSynchronization();
        try {
            AbonoResponseDTO response = payService.registrarNuevoAbono(abono(cuenta.getId(), 100.0));
            assertEquals(EstadoPagoEnum.COMPLETADO, response.estado());

            // Antes de commit no debe haberse invalidado el caché
            verify(reportesService, never()).invalidarCacheEvento(any());

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(reportesService).invalidarCacheEvento(evento.getId());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void anularAbono_difiereInvalidacionCacheHastaAfterCommitYNoFallaSiCacheLanzaExcepcion() {
        TenantContext.setCurrentTenant(TENANT);
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());

        AccountPayEntity cuenta = new AccountPayEntity();
        cuenta.setId(UUID.randomUUID());
        cuenta.setTarifaCongelada(BigDecimal.valueOf(100.0));
        cuenta.setTotalAbonado(BigDecimal.valueOf(100.0));
        cuenta.setCodigoMoneda(MonedasEnum.PEN);
        cuenta.setEstado(EstadoPagoEnum.COMPLETADO);
        cuenta.setParticipante(participante);

        TransaccionEntity t1 = new TransaccionEntity();
        t1.setId(UUID.randomUUID());
        t1.setMonto(BigDecimal.valueOf(100.0));
        t1.setEstado(EstadoTransaccionEnum.ACTIVA);
        t1.setAccountPay(cuenta);

        when(transaccionRepository.findById(t1.getId())).thenReturn(Optional.of(t1));
        when(accountPayRepository.findByIdForUpdate(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.findByIdForUpdate(t1.getId())).thenReturn(Optional.of(t1));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(transaccionRepository.findByAccountPayIdAndEstado(cuenta.getId(), EstadoTransaccionEnum.ACTIVA))
                .thenReturn(List.of());
        when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("Cache error")).when(reportesService).invalidarCacheEvento(evento.getId());

        TransactionSynchronizationManager.initSynchronization();
        try {
            TransaccionDTO resultado = payService.anularAbono(
                    t1.getId(), new AnularAbonoRequestDTO("Reversión"), UUID.randomUUID());
            assertEquals(EstadoTransaccionEnum.ANULADA, resultado.estado());
            verify(reportesService, never()).invalidarCacheEvento(any());

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(reportesService).invalidarCacheEvento(evento.getId());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void listarCuentas_consumeTarifaResponseDTOInmutableDesdeCache() {
        TarifaResponseDTO tarifaVip = new TarifaResponseDTO(
                UUID.randomUUID(),
                "VIP",
                Map.of(MonedasEnum.PEN, new BigDecimal("250.00"), MonedasEnum.USD, new BigDecimal("70.00")),
                null,
                null,
                false,
                1,
                List.of(),
                "Tarifa VIP");
        when(tarifaConfigService.obtenerTarifasTenant()).thenReturn(List.of(tarifaVip));

        CuentaCobroProjection row = mock(CuentaCobroProjection.class);
        when(row.getDocumento()).thenReturn("11223344");
        when(row.getNombreCompleto()).thenReturn("Luis Torres");
        when(row.getCategoriaTarifa()).thenReturn("VIP");
        when(row.getCodigoMoneda()).thenReturn("PEN");
        when(row.getMontoObjetivo()).thenReturn(new BigDecimal("250.00"));
        when(row.getTotalAbonado()).thenReturn(BigDecimal.ZERO);
        when(row.getSaldoPendiente()).thenReturn(new BigDecimal("250.00"));
        when(row.getEstadoPago()).thenReturn(EstadoPagoEnum.PENDIENTE);

        when(accountPayRepository.buscarResumenes(eq(null), eq(null), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        Page<CuentaCobroResumenDTO> page = payService.listarCuentas(null, null, null, PageRequest.of(0, 20));
        assertEquals(1, page.getTotalElements());
        assertEquals(new BigDecimal("250.00"), page.getContent().get(0).preciosDisponibles().get("PEN"));
        assertEquals(new BigDecimal("70.00"), page.getContent().get(0).preciosDisponibles().get("USD"));
    }
}