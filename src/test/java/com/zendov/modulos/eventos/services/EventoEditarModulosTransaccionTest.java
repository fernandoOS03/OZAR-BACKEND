package com.zendov.modulos.eventos.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.eventos.dtos.EventoRequestDTO;
import com.zendov.modulos.eventos.dtos.EventoResponseDTO;
import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventConfigurationRepository;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.reportes.services.ReportesService;

/**
 * N-01: {@code editarEvento} debe persistir dentro de una transaccion corta y
 * ejecutar el recalculo de estados y el calculo de metricas despues del commit,
 * sin transaccion activa (el guard de {@code TenantRunner} lo exige).
 *
 * <p>
 * La transaccion se simula con un {@link PlatformTransactionManager} mockeado
 * que mantiene un flag "dentro de transaccion" (true tras {@code getTransaction},
 * false tras {@code commit}/{@code rollback}). Es un test unitario; no sustituye
 * a una prueba de integracion contra PostgreSQL.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EventoEditarModulosTransaccionTest {

    private static final String TENANT = "evt_congreso_2026";

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private EventConfigurationRepository eventConfigurationRepository;

    @Mock
    private EventoParticipantesSyncService eventoParticipantesSyncService;

    @Mock
    private ReportesService reportesService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private EventoService eventoService;

    private final AtomicBoolean enTransaccion = new AtomicBoolean(false);
    private final AtomicBoolean saveEnTransaccion = new AtomicBoolean(false);
    private final AtomicBoolean recalculoEnTransaccion = new AtomicBoolean(true);
    private final AtomicBoolean metricasEnTransaccion = new AtomicBoolean(true);
    private final AtomicBoolean metricasInvocadas = new AtomicBoolean(false);

    private UUID eventoId;
    private EventoEntity entidad;
    private EventConfiguration config;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenAnswer(inv -> {
            enTransaccion.set(true);
            return new SimpleTransactionStatus();
        });
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).commit(any());
        doAnswer(inv -> {
            enTransaccion.set(false);
            return null;
        }).when(transactionManager).rollback(any());

        eventoId = UUID.randomUUID();
        entidad = new EventoEntity();
        entidad.setId(eventoId);
        entidad.setNombre("Congreso 2026");
        entidad.setSlug("congreso-2026");
        entidad.setTenantId(TENANT);
        entidad.setActivo(true);
        entidad.setFechaInicio(LocalDate.now().plusDays(5));
        entidad.setFechaFin(LocalDate.now().plusDays(7));

        config = new EventConfiguration();
        config.setPagosActivo(false);
        config.setGruposActivo(true);
        config.setHotelesActivo(true);
        config.setViajesActivo(true);
        config.setBoletosActivo(true);
        config.setNotificacionesActivo(true);
        config.setFotochecksActivo(true);
        entidad.setConfiguration(config);

        when(eventoRepository.findById(eventoId)).thenReturn(Optional.of(entidad));
        when(eventoRepository.save(any(EventoEntity.class))).thenAnswer(inv -> {
            saveEnTransaccion.set(enTransaccion.get());
            return inv.getArgument(0);
        });

        doAnswer(inv -> {
            recalculoEnTransaccion.set(enTransaccion.get());
            return null;
        }).when(eventoParticipantesSyncService).recalcularEstadosParticipantes(
                any(EventoEntity.class), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean());

        when(reportesService.obtenerResumen(eventoId)).thenAnswer(inv -> {
            metricasInvocadas.set(true);
            metricasEnTransaccion.set(enTransaccion.get());
            return null;
        });
    }

    /** Request que replica la configuracion actual de modulos de la entidad (sin cambios). */
    private EventoRequestDTO requestSinCambiosDeModulos() {
        EventoRequestDTO dto = new EventoRequestDTO();
        dto.setNombre("Congreso 2026 (editado)");
        dto.setSlug("congreso-2026");
        dto.setFechaInicio(entidad.getFechaInicio());
        dto.setFechaFin(entidad.getFechaFin());
        dto.setRequierePagos(config.isPagosActivo());
        dto.setRequiereGrupos(config.isGruposActivo());
        dto.setRequiereHoteles(config.isHotelesActivo());
        dto.setRequiereViajes(config.isViajesActivo());
        dto.setRequiereBoletos(config.isBoletosActivo());
        dto.setRequiereCorreos(config.isNotificacionesActivo());
        dto.setRequiereFotochecks(config.isFotochecksActivo());
        return dto;
    }

    @Test
    @DisplayName("Cambiar requierePagos recalcula una vez, con el estado previo, y fuera de la transaccion")
    void cambiarPagosInvocaRecalculoUnaVezFueraDeTransaccion() {
        EventoRequestDTO request = requestSinCambiosDeModulos();
        request.setRequierePagos(true);

        EventoResponseDTO resultado = eventoService.editarEvento(eventoId, request);

        // La persistencia ocurre dentro de la transaccion
        assertTrue(saveEnTransaccion.get(), "save debe ejecutarse dentro de la transaccion");
        verify(transactionManager, times(1)).getTransaction(any());
        verify(transactionManager, times(1)).commit(any());
        verify(transactionManager, never()).rollback(any());

        // El recalculo ocurre una sola vez, tras el commit, con los flags anteriores
        verify(eventoParticipantesSyncService, times(1)).recalcularEstadosParticipantes(
                same(entidad), eq(false), eq(true), eq(true), eq(true), eq(true));
        assertFalse(recalculoEnTransaccion.get(), "el recalculo no debe ejecutarse con transaccion activa");
        assertFalse(enTransaccion.get());

        // La respuesta refleja los nuevos flags y el nombre editado
        assertTrue(resultado.isRequierePagos());
        assertEquals("Congreso 2026 (editado)", resultado.getNombre());
    }

    @Test
    @DisplayName("Cambiar otro modulo (hoteles) tambien dispara un unico recalculo fuera de la transaccion")
    void cambiarHotelesInvocaRecalculoUnaVezFueraDeTransaccion() {
        EventoRequestDTO request = requestSinCambiosDeModulos();
        request.setRequiereHoteles(false);

        eventoService.editarEvento(eventoId, request);

        verify(eventoParticipantesSyncService, times(1)).recalcularEstadosParticipantes(
                same(entidad), eq(false), eq(true), eq(true), eq(true), eq(true));
        assertFalse(recalculoEnTransaccion.get(), "el recalculo no debe ejecutarse con transaccion activa");
    }

    @Test
    @DisplayName("Las metricas de mapToDTO se calculan despues del commit, sin transaccion activa")
    void metricasSeCalculanFueraDeTransaccion() {
        EventoRequestDTO request = requestSinCambiosDeModulos();
        request.setRequierePagos(true);

        eventoService.editarEvento(eventoId, request);

        assertTrue(metricasInvocadas.get(), "debe consultarse el resumen de metricas");
        assertFalse(metricasEnTransaccion.get(), "las metricas no deben calcularse con transaccion activa");
    }

    @Test
    @DisplayName("Editar sin cambios de modulos no invoca el recalculo, pero persiste y calcula metricas")
    void sinCambiosDeModulosNoInvocaRecalculo() {
        EventoResponseDTO resultado = eventoService.editarEvento(eventoId, requestSinCambiosDeModulos());

        verifyNoInteractions(eventoParticipantesSyncService);
        verify(eventoRepository, times(1)).save(same(entidad));
        assertTrue(saveEnTransaccion.get(), "save debe ejecutarse dentro de la transaccion");
        verify(transactionManager, times(1)).commit(any());
        assertEquals("Congreso 2026 (editado)", resultado.getNombre());
        assertTrue(metricasInvocadas.get());
        assertFalse(metricasEnTransaccion.get());
    }

    @Test
    @DisplayName("Si la validacion falla dentro de la transaccion se hace rollback y no hay recalculo")
    void errorDeValidacionHaceRollbackYNoRecalcula() {
        EventoRequestDTO request = requestSinCambiosDeModulos();
        request.setRequierePagos(true);
        request.setFechaInicio(LocalDate.now().plusDays(10));
        request.setFechaFin(LocalDate.now().plusDays(1));

        assertThrows(BadRequestException.class, () -> eventoService.editarEvento(eventoId, request));

        verify(transactionManager, times(1)).rollback(any());
        verify(transactionManager, never()).commit(any());
        verify(eventoRepository, never()).save(any(EventoEntity.class));
        verifyNoInteractions(eventoParticipantesSyncService);
        assertFalse(enTransaccion.get());
    }

}
