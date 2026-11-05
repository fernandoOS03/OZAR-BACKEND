package com.zendov.modulos.pagos.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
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

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.modulos.pagos.repositories.TransaccionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoPagoEnum;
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
    private FormPricingValidationService formPricingValidationService;

    @Mock
    private TarifaEvaluatorService tarifaEvaluatorService;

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
                MonedasEnum.PEN.name(),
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

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));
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

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));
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

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));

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

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 40.0));

        assertEquals(BigDecimal.valueOf(100), cuenta.getTarifaCongelada());
        assertEquals(0, BigDecimal.valueOf(40).compareTo(cuenta.getTotalAbonado()));
        assertEquals(EstadoPagoEnum.PARCIAL, cuenta.getEstado());
        verify(transaccionRepository).save(any());
    }

    @Test
    void abonoQueSuperaLimiteFisicoSeRechazaAntesDePersistir() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 100.0, participante);

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));

        assertThrows(UnprocessableEntityException.class,
                () -> payService.registrarNuevoAbono(abono(cuenta.getId(), 2.0)));
        verify(transaccionRepository, never()).save(any());
    }
}
