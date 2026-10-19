package com.zendov.eventos.modulos.pagos.listeners;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.eventos.core.security.services.EventModuleCapabilityService;
import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.eventos.repositories.EventoRepository;
import com.zendov.eventos.modulos.pagos.entities.AccountPayEntity;
import com.zendov.eventos.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.eventos.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.eventos.modulos.pagos.repositories.TarifaConfigRepository;
import com.zendov.eventos.modulos.pagos.services.TarifaEvaluatorService;
import com.zendov.eventos.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.shared.enums.EstadoPagoEnum;
import com.zendov.eventos.shared.enums.ModuloEnum;
import com.zendov.eventos.shared.enums.MonedasEnum;
import com.zendov.eventos.shared.events.ParticipanteRegistradoEvent;
import com.zendov.eventos.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class PagosEventListenerTest {

    @Mock
    private AccountPayRepository accountPayRepository;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private TarifaConfigRepository tarifaConfigRepository;
    @Mock
    private TarifaEvaluatorService tarifaEvaluatorService;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private EventModuleCapabilityService moduleCapabilityService;

    @InjectMocks
    private PagosEventListener listener;

    private UUID eventoId;
    private UUID participanteId;
    private EventoEntity evento;
    private ParticipantsEntity participante;

    @BeforeEach
    void setUp() {
        eventoId = UUID.randomUUID();
        participanteId = UUID.randomUUID();

        evento = new EventoEntity();
        evento.setId(eventoId);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setRespuestasDinamicas(Map.of("pais", "Peru"));
    }

    @Test
    void cuandoModuloPagosEstaDeshabilitado_marcaEstadoPagoNoAplica() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)).thenReturn(false);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        assertEquals(EstadoPagoEnum.NO_APLICA, participante.getEstadoPago());
        verify(participantRepository).save(participante);
        verify(accountPayRepository, never()).save(any());
    }

    @Test
    void cuandoModuloPagosEstaHabilitado_creaCuentaPagoConTarifaEstimada() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());
        when(accountPayRepository.save(any(AccountPayEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setNombre("Tarifa General");
        tarifa.setPrecios(Map.of(MonedasEnum.USD, BigDecimal.valueOf(150.00), MonedasEnum.PEN, BigDecimal.valueOf(550.00)));

        when(tarifaConfigRepository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifa));
        when(tarifaEvaluatorService.evaluarTarifa(eq(participante), anyList())).thenReturn(tarifa);

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
        verify(accountPayRepository).save(captor.capture());

        AccountPayEntity cuentaGuardada = captor.getValue();
        assertEquals(participante, cuentaGuardada.getParticipante());
        assertEquals(BigDecimal.valueOf(150.00), cuentaGuardada.getTarifaEstimada());
        assertEquals(BigDecimal.ZERO, cuentaGuardada.getTotalAbonado());
        assertEquals(MonedasEnum.USD, cuentaGuardada.getCodigoMoneda());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuentaGuardada.getEstado());

        assertEquals(EstadoPagoEnum.PENDIENTE, participante.getEstadoPago());
        verify(participantRepository).save(participante);
    }
}
