package com.zendov.modulos.pagos.listeners;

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

import com.zendov.core.security.services.EventModuleCapabilityService;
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
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.MonedasEnum;
import com.zendov.shared.events.ParticipanteRegistradoEvent;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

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
        when(accountPayRepository.save(any(AccountPayEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setNombre("Tarifa General");
        tarifa.setPrecios(
                Map.of(MonedasEnum.USD, BigDecimal.valueOf(150.00), MonedasEnum.PEN, BigDecimal.valueOf(550.00)));

        when(tarifaConfigRepository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifa));
        when(tarifaEvaluatorService.evaluarTarifa(eq(participante), anyList())).thenReturn(tarifa);

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
        verify(accountPayRepository).save(captor.capture());

        AccountPayEntity cuentaGuardada = captor.getValue();
        assertEquals(participante, cuentaGuardada.getParticipante());
        assertEquals(BigDecimal.valueOf(550.00), cuentaGuardada.getTarifaEstimada());
        assertNull(cuentaGuardada.getTarifaCongelada());
        assertEquals(BigDecimal.ZERO, cuentaGuardada.getTotalAbonado());
        assertEquals(MonedasEnum.PEN, cuentaGuardada.getCodigoMoneda());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuentaGuardada.getEstado());

        assertEquals("Tarifa General", participante.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, participante.getEstadoPago());
        verify(participantRepository).save(participante);
    }

    @Test
    void cuandoNoHayTarifasVigentesPorFecha_aplicaTarifaBaseComoRespaldo() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());
        when(accountPayRepository.save(any(AccountPayEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // buscarTarifasVigentes retorna lista vacía (ej. fecha fuera de rango)
        when(tarifaConfigRepository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of());

        TarifaConfigEntity tarifaBase = new TarifaConfigEntity();
        tarifaBase.setNombre("Tarifa Base General");
        tarifaBase.setEsTarifaBase(true);
        tarifaBase.setPrecios(Map.of(MonedasEnum.PEN, BigDecimal.valueOf(300.00)));

        when(tarifaConfigRepository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.of(tarifaBase));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
        verify(accountPayRepository).save(captor.capture());

        AccountPayEntity cuentaGuardada = captor.getValue();
        assertEquals(BigDecimal.valueOf(300.00), cuentaGuardada.getTarifaEstimada());
        assertNull(cuentaGuardada.getTarifaCongelada());
        assertEquals(MonedasEnum.PEN, cuentaGuardada.getCodigoMoneda());
        assertEquals("Tarifa Base General", participante.getCategoriaTarifa());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuentaGuardada.getEstado());
        assertEquals(EstadoPagoEnum.PENDIENTE, participante.getEstadoPago());
    }

    @Test
    void cuandoTarifaTienePrecioCero_marcaEstadoExoneradoYTarifaCongeladaCero() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());
        when(accountPayRepository.save(any(AccountPayEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TarifaConfigEntity tarifa = new TarifaConfigEntity();
        tarifa.setNombre("Beca Completa");
        tarifa.setPrecios(Map.of(MonedasEnum.PEN, BigDecimal.ZERO));

        when(tarifaConfigRepository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of(tarifa));
        when(tarifaEvaluatorService.evaluarTarifa(eq(participante), anyList())).thenReturn(tarifa);

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
        verify(accountPayRepository).save(captor.capture());

        AccountPayEntity cuentaGuardada = captor.getValue();
        assertEquals(BigDecimal.ZERO, cuentaGuardada.getTarifaEstimada());
        assertEquals(BigDecimal.ZERO, cuentaGuardada.getTarifaCongelada());
        assertEquals(EstadoPagoEnum.EXONERADO, cuentaGuardada.getEstado());
        assertEquals(EstadoPagoEnum.EXONERADO, participante.getEstadoPago());
        assertEquals("Beca Completa", participante.getCategoriaTarifa());
        verify(participantRepository).save(participante);
    }

    @Test
    void cuandoNoHayTarifasEnElEvento_creaCuentaPagoConTarifaNulaYParticipantePendiente() {
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(moduleCapabilityService.isModuleEnabledForEntity(evento, ModuloEnum.PAGOS)).thenReturn(true);
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(accountPayRepository.findByParticipanteId(participanteId)).thenReturn(Optional.empty());
        when(accountPayRepository.save(any(AccountPayEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(tarifaConfigRepository.buscarTarifasVigentes(any(LocalDate.class))).thenReturn(List.of());
        when(tarifaConfigRepository.findFirstByEsTarifaBaseTrue()).thenReturn(Optional.empty());

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.onParticipanteRegistrado(event);

        ArgumentCaptor<AccountPayEntity> captor = ArgumentCaptor.forClass(AccountPayEntity.class);
        verify(accountPayRepository).save(captor.capture());

        AccountPayEntity cuentaGuardada = captor.getValue();
        assertEquals(participante, cuentaGuardada.getParticipante());
        assertNull(cuentaGuardada.getTarifaEstimada());
        assertNull(cuentaGuardada.getTarifaCongelada());
        assertEquals(BigDecimal.ZERO, cuentaGuardada.getTotalAbonado());
        assertEquals(EstadoPagoEnum.PENDIENTE, cuentaGuardada.getEstado());

        assertNull(participante.getCategoriaTarifa());
        assertNotNull(participante.getAccountPay());
        assertEquals(EstadoPagoEnum.PENDIENTE, participante.getEstadoPago());
        verify(participantRepository).save(participante);
    }
}
