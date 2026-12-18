package com.zendov.modulos.eventos.services;

import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.pagos.entities.AccountPayEntity;
import com.zendov.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.modulos.pagos.services.TarifaConfigService;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventoParticipantesSyncServiceTest {

    @Mock
    private TenantRunner tenantRunner;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private EventConfigurationRepository eventConfigurationRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private AccountPayRepository accountPayRepository;
    @Mock
    private TarifaConfigService tarifaConfigService;

    @InjectMocks
    private EventoParticipantesSyncService syncService;

    @BeforeEach
    void setUp() {
        doAnswer(inv -> {
            ((Runnable) inv.getArgument(1)).run();
            return null;
        }).when(tenantRunner).runInTenantContext(anyString(), any(Runnable.class));
    }

    private EventoEntity eventoConPagos(boolean pagosActivo, boolean gruposActivo) {
        EventoEntity evento = new EventoEntity();
        evento.setId(UUID.randomUUID());
        evento.setNombre("Congreso 2026");
        evento.setSlug("congreso-2026");
        evento.setTenantId("evt_congreso_2026");
        evento.setConfiguration(EventConfiguration.builder()
                .evento(evento)
                .pagosActivo(pagosActivo)
                .gruposActivo(gruposActivo)
                .build());
        return evento;
    }

    private ParticipantsEntity participante(UUID id, EstadoPagoEnum estadoPago) {
        ParticipantsEntity p = new ParticipantsEntity();
        p.setId(id);
        p.setEstadoPago(estadoPago);
        return p;
    }

    @Test
    @DisplayName("A-04: Al habilitar pagos consulta findByParticipanteIdIn por lote y nunca accountPayRepository.findAll()")
    void recalcularEstados_habilitarPagos_consultaCuentasPorLoteSinFindAll() {
        EventoEntity evento = eventoConPagos(true, false);

        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();

        ParticipantsEntity p1 = participante(id1, EstadoPagoEnum.NO_APLICA);
        ParticipantsEntity p2 = participante(id2, EstadoPagoEnum.NO_APLICA);
        ParticipantsEntity p3 = participante(id3, EstadoPagoEnum.NO_APLICA);

        Page<ParticipantsEntity> page0 = new PageImpl<>(List.of(p1, p2), PageRequest.of(0, 200), 201);
        Page<ParticipantsEntity> page1 = new PageImpl<>(List.of(p3), PageRequest.of(1, 200), 201);

        when(participantRepository.findAllWithRelations(any(Pageable.class)))
                .thenReturn(page0)
                .thenReturn(page1);

        AccountPayEntity cuentaP1 = new AccountPayEntity();
        cuentaP1.setParticipante(p1);
        cuentaP1.setEstado(EstadoPagoEnum.COMPLETADO);

        AccountPayEntity cuentaP3 = new AccountPayEntity();
        cuentaP3.setParticipante(p3);
        cuentaP3.setEstado(EstadoPagoEnum.PARCIAL);

        when(accountPayRepository.findByParticipanteIdIn(List.of(id1, id2))).thenReturn(List.of(cuentaP1));
        when(accountPayRepository.findByParticipanteIdIn(List.of(id3))).thenReturn(List.of(cuentaP3));

        syncService.recalcularEstadosParticipantes(evento, false, false, false, false, false);

        verify(accountPayRepository, never()).findAll();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<UUID>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(accountPayRepository, times(2)).findByParticipanteIdIn(idsCaptor.capture());

        List<Collection<UUID>> batches = idsCaptor.getAllValues();
        assertEquals(2, batches.size());
        assertTrue(batches.get(0).containsAll(List.of(id1, id2)) && batches.get(0).size() == 2);
        assertTrue(batches.get(1).containsAll(List.of(id3)) && batches.get(1).size() == 1);

        assertEquals(EstadoPagoEnum.COMPLETADO, p1.getEstadoPago());
        assertEquals(EstadoPagoEnum.PENDIENTE, p2.getEstadoPago());
        assertEquals(EstadoPagoEnum.PARCIAL, p3.getEstadoPago());

        verify(participantRepository, times(2)).saveAll(any());
        verify(tarifaConfigService).sincronizarCuentasPendientes();
    }

    @Test
    @DisplayName("A-04: Si no se habilita pagos en esta edición no consulta accountPayRepository")
    void recalcularEstados_sinActivarPagos_noConsultaAccountPay() {
        EventoEntity evento = eventoConPagos(false, true);
        ParticipantsEntity p1 = participante(UUID.randomUUID(), EstadoPagoEnum.NO_APLICA);
        p1.setEstadoGrupo(EstadoGrupoEnum.NO_APLICA);

        when(participantRepository.findAllWithRelations(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p1)));

        syncService.recalcularEstadosParticipantes(evento, false, false, false, false, false);

        verify(accountPayRepository, never()).findAll();
        verify(accountPayRepository, never()).findByParticipanteIdIn(any());
        verify(tarifaConfigService, never()).sincronizarCuentasPendientes();
        assertEquals(EstadoGrupoEnum.PENDIENTE, p1.getEstadoGrupo());
    }
}
