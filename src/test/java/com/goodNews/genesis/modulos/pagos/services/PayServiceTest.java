package com.goodNews.genesis.modulos.pagos.services;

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

import com.goodNews.genesis.core.multitenancy.TenantContext;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import com.goodNews.genesis.modulos.correos.services.PlantillaCorreoService;
import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.pagos.dtos.AbonoRequestDTO;
import com.goodNews.genesis.modulos.pagos.entities.AccountPayEntity;
import com.goodNews.genesis.modulos.pagos.repositories.AccountPayRepository;
import com.goodNews.genesis.modulos.pagos.repositories.TarifaConfigRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoPagoEnum;
import com.goodNews.genesis.shared.enums.MonedasEnum;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;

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
    private PlantillaCorreoService plantillaCorreoService;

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
        verify(plantillaCorreoService).resolverYEnviar(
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
        verify(plantillaCorreoService).resolverYEnviar(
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

        verify(plantillaCorreoService, never()).resolverYEnviar(any(), any(), any());
    }
}