package com.goodNews.genesis.modulos.correos.listeners;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.events.ParticipanteConfirmadoEvent;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import org.junit.jupiter.api.BeforeEach;
import com.goodNews.genesis.core.multitenancy.TenantRunner;

@ExtendWith(MockitoExtension.class)
class ConfirmacionEventListenerTest {

    private static final String TENANT = "evt_test";

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private PlantillaCorreoService plantillaCorreoService;

    @Mock
    private TenantRunner tenantRunner;

    @Mock
    private com.goodNews.genesis.core.security.services.EventModuleCapabilityService moduleCapabilityService;

    @InjectMocks
    private ConfirmacionEventListener listener;

    @BeforeEach
    void setUp() {
        lenient().doAnswer(invocation -> {
            Runnable action = invocation.getArgument(1);
            action.run();
            return null;
        }).when(tenantRunner).runInTenantContext(anyString(), any(Runnable.class));

        lenient().when(moduleCapabilityService.isModuleEnabledForEntity(any(), any())).thenReturn(true);
    }

    @AfterEach
    void limpiarTenant() {
        TenantContext.clear();
    }

    private ParticipanteConfirmadoEvent evento(UUID participanteId) {
        return new ParticipanteConfirmadoEvent(this, participanteId, true);
    }

    @Test
    void participanteConfirmadoEnviaCorreoFinal() {
        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        EventoEntity evento = new EventoEntity();
        when(participantRepository.findById(id)).thenReturn(Optional.of(participante));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));

        listener.handleParticipanteConfirmado(evento(id));

        verify(plantillaCorreoService).resolverYEnviar(eq(TipoDisparadorEnum.CONFIRMACION_FINAL),
                eq(participante), eq(evento));
    }

    @Test
    void sinTenantNoEnviaCorreo() {
        UUID id = UUID.randomUUID();

        listener.handleParticipanteConfirmado(evento(id));

        verify(plantillaCorreoService, never()).resolverYEnviar(
                eq(TipoDisparadorEnum.CONFIRMACION_FINAL),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void tenantPublicNoEnviaCorreo() {
        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant(TenantContext.DEFAULT_TENANT);

        listener.handleParticipanteConfirmado(evento(id));

        verify(plantillaCorreoService, never()).resolverYEnviar(
                eq(TipoDisparadorEnum.CONFIRMACION_FINAL),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void participanteNoEncontradoNoEnviaCorreo() {
        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant(TENANT);
        when(participantRepository.findById(id)).thenReturn(Optional.empty());

        listener.handleParticipanteConfirmado(evento(id));

        verify(plantillaCorreoService, never()).resolverYEnviar(
                eq(TipoDisparadorEnum.CONFIRMACION_FINAL),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void errorAlEnviarNoSePropaga() {
        UUID id = UUID.randomUUID();
        TenantContext.setCurrentTenant(TENANT);
        ParticipantsEntity participante = new ParticipantsEntity();
        EventoEntity evento = new EventoEntity();
        when(participantRepository.findById(id)).thenReturn(Optional.of(participante));
        when(eventoRepository.findByTenantId(TENANT)).thenReturn(Optional.of(evento));
        org.mockito.Mockito.doThrow(new RuntimeException("SES caído"))
                .when(plantillaCorreoService)
                .resolverYEnviar(eq(TipoDisparadorEnum.CONFIRMACION_FINAL), eq(participante), eq(evento));

        listener.handleParticipanteConfirmado(evento(id));
    }
}