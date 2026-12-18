package com.zendov.modulos.notificaciones.listeners;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.core.security.services.EventModuleCapabilityService;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.notificaciones.repositories.PlantillaNotificacionRepository;
import com.zendov.modulos.notificaciones.services.PlantillaNotificacionService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.ModuloEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;
import com.zendov.shared.events.CorreoDisparadorEvent;
import com.zendov.shared.events.ParticipanteConfirmadoEvent;
import com.zendov.shared.events.ParticipanteRegistradoEvent;

@ExtendWith(MockitoExtension.class)
class NotificacionEventListenerTest {

    private static final String TENANT = "tenant_test";

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private PlantillaNotificacionService plantillaNotificacionService;

    @Mock
    private PlantillaNotificacionRepository plantillaNotificacionRepository;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private EventModuleCapabilityService moduleCapabilityService;

    @InjectMocks
    private NotificacionEventListener listener;

    @BeforeEach
    void setUp() {
        lenient().doAnswer(invocation -> {
            Runnable action = invocation.getArgument(1);
            action.run();
            return null;
        }).when(tenantRunner).runInTenantContext(anyString(), any(Runnable.class));

        lenient().when(moduleCapabilityService.isModuleEnabledForEntity(any(), eq(ModuloEnum.NOTIFICACIONES)))
                .thenReturn(true);
        lenient().when(moduleCapabilityService.isModuleEnabledForEntity(any(), eq(ModuloEnum.BOLETOS)))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void participanteConfirmadoEnviaConfirmacionFinalYEntregaBoletoSiAplica() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();
        TenantContext.setCurrentTenant(TENANT);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setRequiereBoletos(true);
        evento.setTenantId(TENANT);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));

        PlantillaNotificacionEntity plantillaBoleto = PlantillaNotificacionEntity.builder()
                .activa(true)
                .tipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO)
                .build();
        when(plantillaNotificacionRepository.findByTipoDisparador(TipoDisparadorEnum.ENTREGA_BOLETO))
                .thenReturn(List.of(plantillaBoleto));

        ParticipanteConfirmadoEvent event = new ParticipanteConfirmadoEvent(
                this, participanteId, eventoId, TENANT, true);

        listener.handleParticipanteConfirmado(event);

        verify(plantillaNotificacionService).resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
        verify(plantillaNotificacionService).resolverYEnviar(TipoDisparadorEnum.ENTREGA_BOLETO, participante, evento);
    }

    @Test
    void participanteRegistradoConEstadoInscritoEnviaRegistroInicial() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.handleParticipanteRegistrado(event);

        verify(plantillaNotificacionService).resolverYEnviar(TipoDisparadorEnum.REGISTRO_INICIAL, participante, evento);
        verify(plantillaNotificacionService, never()).resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
    }

    @Test
    void participanteRegistradoDirectoACompletadoNoEnviaRegistroInicialSinoConfirmacionFinal() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);
        listener.handleParticipanteRegistrado(event);

        // Anti-doble-correo: Solo CONFIRMACION_FINAL, CERO REGISTRO_INICIAL
        verify(plantillaNotificacionService, never()).resolverYEnviar(TipoDisparadorEnum.REGISTRO_INICIAL, participante, evento);
        verify(plantillaNotificacionService).resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_FINAL, participante, evento);
    }

    @Test
    void correoDisparadorGenericoEnviaNotificacion() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();

        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));

        CorreoDisparadorEvent event = new CorreoDisparadorEvent(this, TipoDisparadorEnum.CONFIRMACION_PAGO,
                participanteId, eventoId);
        listener.handleCorreoDisparador(event);

        verify(plantillaNotificacionService).resolverYEnviar(TipoDisparadorEnum.CONFIRMACION_PAGO, participante, evento);
    }

    @Test
    void anotacionesAsyncVerificanExecutorPropioEnTodosLosListeners() throws Exception {
        var m1 = NotificacionEventListener.class.getMethod("handleParticipanteConfirmado", ParticipanteConfirmadoEvent.class);
        var m2 = NotificacionEventListener.class.getMethod("handleParticipanteRegistrado", ParticipanteRegistradoEvent.class);
        var m3 = NotificacionEventListener.class.getMethod("handleCorreoDisparador", CorreoDisparadorEvent.class);

        org.springframework.scheduling.annotation.Async a1 = m1.getAnnotation(org.springframework.scheduling.annotation.Async.class);
        org.springframework.scheduling.annotation.Async a2 = m2.getAnnotation(org.springframework.scheduling.annotation.Async.class);
        org.springframework.scheduling.annotation.Async a3 = m3.getAnnotation(org.springframework.scheduling.annotation.Async.class);

        org.junit.jupiter.api.Assertions.assertNotNull(a1);
        org.junit.jupiter.api.Assertions.assertEquals("notificacionesExecutor", a1.value());

        org.junit.jupiter.api.Assertions.assertNotNull(a2);
        org.junit.jupiter.api.Assertions.assertEquals("notificacionesExecutor", a2.value());

        org.junit.jupiter.api.Assertions.assertNotNull(a3);
        org.junit.jupiter.api.Assertions.assertEquals("notificacionesExecutor", a3.value());
    }

    @Test
    void handleParticipanteRegistradoCapturaExcepcionesSinRelanzar() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        org.mockito.Mockito.doThrow(new RuntimeException("Fallo en BD")).when(tenantRunner).runInTenantContext(anyString(), any(Runnable.class));

        ParticipanteRegistradoEvent event = new ParticipanteRegistradoEvent(this, participanteId, null, eventoId);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> listener.handleParticipanteRegistrado(event));
    }

    @Test
    void handleCorreoDisparadorCapturaExcepcionesSinRelanzar() {
        UUID participanteId = UUID.randomUUID();
        UUID eventoId = UUID.randomUUID();
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(TENANT);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        org.mockito.Mockito.doThrow(new RuntimeException("Fallo en BD")).when(tenantRunner).runInTenantContext(anyString(), any(Runnable.class));

        CorreoDisparadorEvent event = new CorreoDisparadorEvent(this, TipoDisparadorEnum.CONFIRMACION_PAGO, participanteId, eventoId);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> listener.handleCorreoDisparador(event));
    }
}