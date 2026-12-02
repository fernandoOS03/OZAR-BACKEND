package com.zendov.modulos.scanner.services;

import com.zendov.core.multitenancy.TenantRunner;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.scanner.dtos.ParticipanteHistorialDTO;
import com.zendov.modulos.scanner.repositories.BeneficioRepository;
import com.zendov.modulos.scanner.repositories.EscaneoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HistorialEscaneoServiceTest {

    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private EscaneoRepository escaneoRepository;
    @Mock
    private TenantRunner tenantRunner;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private BeneficioRepository beneficioRepository;

    @InjectMocks
    private HistorialEscaneoService historialEscaneoService;

    @Test
    @DisplayName("obtenerHistorialEventosPaginado acota a máximo 100 participantes y opera dentro del contexto del tenant")
    void obtenerHistorialEventosPaginado_acotaAMaximo100() {
        UUID eventoId = UUID.randomUUID();
        String tenantId = "evt_scanner_hist";
        EventoEntity evento = new EventoEntity();
        evento.setId(eventoId);
        evento.setTenantId(tenantId);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(evento));
        when(tenantRunner.runInTenantContext(eq(tenantId), any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());

        List<ParticipantsEntity> lista150 = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            ParticipantsEntity p = new ParticipantsEntity();
            p.setId(UUID.randomUUID());
            lista150.add(p);
        }

        when(participantRepository.findConfirmadosParaScannerPaginado(any(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    Pageable p = inv.getArgument(1);
                    int limit = Math.min(lista150.size(), p.getPageSize());
                    return new PageImpl<>(lista150.subList(0, limit), p, lista150.size());
                });
        when(beneficioRepository.findByEstadoTrueOrderByOrdenAsc()).thenReturn(Collections.emptyList());

        Page<ParticipanteHistorialDTO> historial = historialEscaneoService
                .obtenerHistorialEventosPaginado(eventoId, null, PageRequest.of(0, 200));

        assertNotNull(historial);
        assertEquals(100, historial.getContent().size());
    }
}
