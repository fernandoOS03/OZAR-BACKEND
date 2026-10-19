package com.zendov.eventos.modulos.pagos.services;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.eventos.core.multitenancy.TenantContext;
import com.zendov.eventos.shared.enums.TipoDisparadorEnum;
import com.zendov.eventos.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.pagos.dtos.AbonoRequestDTO;
import com.zendov.eventos.modulos.pagos.entities.AccountPayEntity;
import com.zendov.eventos.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.eventos.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.shared.enums.EstadoPagoEnum;
import com.zendov.eventos.shared.enums.MonedasEnum;
import com.zendov.eventos.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class PayServiceTest {

    private static final String TENANT = "evt_test";

    @Mock
    private TarifaConfigRepository tarifaConfigRepository;

    @Mock
    private AccountPayRepository accountPayRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private PlantillaNotificacionService plantillaNotificacionService;

    @Mock
    private FormPricingValidationService formPricingValidationService;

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
                null
        );
    }

    @Test
    void abonoQueCompletaElPagoEnviaConfirmacionPago() {
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);
        EventoEntity evento = new EventoEntity();

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 100.0));

        verify(participantStateContextService).recalcularYNotificar(participante, evento);
        verify(plantillaNotificacionService).resolverYEnviar(
                eq(TipoDisparadorEnum.CONFIRMACION_PAGO), eq(participante), eq(evento));
    }

    @Test
    void abonoParcialEnviaConfirmacionPago() {
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);
        EventoEntity evento = new EventoEntity();

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 40.0));

        verify(participantStateContextService).recalcularEstado(participante, evento);
        verify(plantillaNotificacionService).resolverYEnviar(
                eq(TipoDisparadorEnum.CONFIRMACION_PAGO), eq(participante), eq(evento));
    }

    @Test
    void sinEventoResolubleNoEnviaCorreo() {
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        AccountPayEntity cuenta = cuentaConTarifaCongelada(100.0, 0.0, participante);

        when(accountPayRepository.findById(cuenta.getId())).thenReturn(Optional.of(cuenta));

        payService.registrarNuevoAbono(abono(cuenta.getId(), 50.0));

        verify(plantillaNotificacionService, never()).resolverYEnviar(any(), any(), any());
    }
}