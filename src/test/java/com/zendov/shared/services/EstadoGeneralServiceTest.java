package com.zendov.shared.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.modulos.participantes.strategies.ParticipantStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.FotocheckStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.GroupStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.HotelStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.PaymentStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.TravelStateStrategy;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;
import com.zendov.shared.events.ParticipanteConfirmadoEvent;

/**
 * Codifica la matriz completa de casos de uso del estado general:
 * 16 combinaciones de módulos habilitados × 3 escenarios de cumplimiento.
 *
 * Regla oficial:
 * - INSCRITO → faltan obligaciones del participante (pago y/o transporte)
 * - CONFIRMADO → obligaciones OK; falta logística (grupo y/o habitación)
 * - COMPLETADO → todas las exigencias del evento cumplidas (o no aplican)
 */
@ExtendWith(MockitoExtension.class)
class EstadoGeneralServiceTest {

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private com.zendov.modulos.eventos.repositories.EventConfigurationRepository eventConfigurationRepository;

    private ParticipantStateContextService service;

    @BeforeEach
    void setUp() {
        service = new ParticipantStateContextService(List.<ParticipantStateStrategy>of(
                new PaymentStateStrategy(),
                new TravelStateStrategy(),
                new HotelStateStrategy(),
                new GroupStateStrategy(),
                new FotocheckStateStrategy()), applicationEventPublisher, eventConfigurationRepository);
    }

    // ── Helpers ────────────────────────────────────────────────────────

    private EventoEntity evento(boolean pagos, boolean viajes, boolean grupos, boolean hoteles) {
        EventoEntity e = new EventoEntity();
        e.setRequierePagos(pagos);
        e.setRequiereViajes(viajes);
        e.setRequiereGrupos(grupos);
        e.setRequiereHoteles(hoteles);
        e.setRequiereFotochecks(false);
        return e;
    }

    private ParticipantsEntity participante(EstadoPagoEnum pago, EstadoTransporteEnum transporte,
            EstadoGrupoEnum grupo, EstadoHospedajeEnum hospedaje) {
        ParticipantsEntity p = new ParticipantsEntity();
        p.setEstadoPago(pago);
        p.setEstadoTransporte(transporte);
        p.setEstadoGrupo(grupo);
        p.setEstadoHospedaje(hospedaje);
        return p;
    }

    private static EstadoGeneralEnum esperadoInicial(boolean pagos, boolean viajes, boolean grupos, boolean hoteles) {
        if (pagos || viajes)
            return EstadoGeneralEnum.INSCRITO;
        if (grupos || hoteles)
            return EstadoGeneralEnum.CONFIRMADO;
        return EstadoGeneralEnum.COMPLETADO;
    }

    private static EstadoGeneralEnum esperadoTrasTier1(boolean grupos, boolean hoteles) {
        return (grupos || hoteles) ? EstadoGeneralEnum.CONFIRMADO : EstadoGeneralEnum.COMPLETADO;
    }

    // ── Matriz completa: 16 combos × 3 escenarios ──────────────────────

    static Stream<Arguments> matrizCompleta() {
        List<Arguments> filas = new ArrayList<>();
        boolean[] flags = { false, true };
        for (boolean pagos : flags) {
            for (boolean viajes : flags) {
                for (boolean grupos : flags) {
                    for (boolean hoteles : flags) {
                        // Escenario 1: todos los módulos habilitados cumplidos → COMPLETADO
                        filas.add(Arguments.of(
                                pagos, viajes, grupos, hoteles,
                                EstadoPagoEnum.COMPLETADO, EstadoTransporteEnum.ASIGNADO,
                                EstadoGrupoEnum.ASIGNADO, EstadoHospedajeEnum.ASIGNADO,
                                EstadoGeneralEnum.COMPLETADO));
                        // Escenario 2: nada cumplido → estado inicial observable
                        filas.add(Arguments.of(
                                pagos, viajes, grupos, hoteles,
                                EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE,
                                esperadoInicial(pagos, viajes, grupos, hoteles)));
                        // Escenario 3: obligaciones del participante OK, logística pendiente
                        filas.add(Arguments.of(
                                pagos, viajes, grupos, hoteles,
                                EstadoPagoEnum.COMPLETADO, EstadoTransporteEnum.ASIGNADO,
                                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE,
                                esperadoTrasTier1(grupos, hoteles)));
                    }
                }
            }
        }
        return filas.stream();
    }

    @ParameterizedTest(name = "P={0} V={1} G={2} H={3} | pago={4} transp={5} grupo={6} hosp={7} → {8}")
    @MethodSource("matrizCompleta")
    void matrizDeEstados(boolean pagos, boolean viajes, boolean grupos, boolean hoteles,
            EstadoPagoEnum pago, EstadoTransporteEnum transporte,
            EstadoGrupoEnum grupo, EstadoHospedajeEnum hospedaje,
            EstadoGeneralEnum esperado) {
        EventoEntity evento = evento(pagos, viajes, grupos, hoteles);
        ParticipantsEntity participante = participante(pago, transporte, grupo, hospedaje);

        service.recalcularEstado(participante, evento);

        assertEquals(esperado, participante.getEstadoGeneral());
    }

    // ── Trayectorias de los casos de uso clave ─────────────────────────

    @Test
    void eventoCompletoSigueLaTrayectoriaCompleta() {
        EventoEntity evento = evento(true, true, true, true);

        // Registro: nada cumplido
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.INSCRITO, p.getEstadoGeneral());

        // Pago + transporte cumplidos
        p.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        p.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, p.getEstadoGeneral());

        // Solo grupo asignado: aún falta hotel
        p.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, p.getEstadoGeneral());

        // Grupo + hotel asignados
        p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.COMPLETADO, p.getEstadoGeneral());
    }

    @Test
    void eventoSimpleSoloInscripcionQuedaCompletadoDeInmediato() {
        EventoEntity evento = evento(false, false, false, false);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE);

        service.recalcularEstado(p, evento);

        assertEquals(EstadoGeneralEnum.COMPLETADO, p.getEstadoGeneral());
    }

    @Test
    void eventoSoloPagosPasaDeInscritoACompletado() {
        EventoEntity evento = evento(true, false, false, false);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.NO_APLICA,
                EstadoGrupoEnum.NO_APLICA, EstadoHospedajeEnum.NO_APLICA);

        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.INSCRITO, p.getEstadoGeneral());

        p.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.COMPLETADO, p.getEstadoGeneral());
    }

    @Test
    void eventoSoloHotelesArrancaConfirmadoYCompletaConHabitacion() {
        EventoEntity evento = evento(false, false, false, true);
        ParticipantsEntity p = participante(EstadoPagoEnum.NO_APLICA, EstadoTransporteEnum.NO_APLICA,
                EstadoGrupoEnum.NO_APLICA, EstadoHospedajeEnum.PENDIENTE);

        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, p.getEstadoGeneral());

        p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.COMPLETADO, p.getEstadoGeneral());
    }

    @Test
    void pagosYHotelesPasanPorConfirmado() {
        EventoEntity evento = evento(true, false, false, true);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.NO_APLICA,
                EstadoGrupoEnum.NO_APLICA, EstadoHospedajeEnum.PENDIENTE);

        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.INSCRITO, p.getEstadoGeneral());

        p.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, p.getEstadoGeneral());

        p.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        service.recalcularEstado(p, evento);
        assertEquals(EstadoGeneralEnum.COMPLETADO, p.getEstadoGeneral());
    }

    // ── Notificación de transición ─────────────────────────────────────

    @Test
    void transicionInscritoAConfirmadoPublicaEvento() {
        EventoEntity evento = evento(true, true, true, true);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE);
        service.recalcularEstado(p, evento);

        p.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        p.setEstadoTransporte(EstadoTransporteEnum.ASIGNADO);

        service.recalcularYNotificar(p, evento);

        verify(applicationEventPublisher).publishEvent(any(ParticipanteConfirmadoEvent.class));
    }

    @Test
    void sinTransicionNoPublicaEvento() {
        EventoEntity evento = evento(true, true, true, true);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE);
        p.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);

        service.recalcularYNotificar(p, evento);

        verify(applicationEventPublisher, never()).publishEvent(any(ParticipanteConfirmadoEvent.class));
    }

    @Test
    void eventoSimplePublicaEventoDeConfirmacionDirecto() {
        EventoEntity evento = evento(false, false, false, false);
        ParticipantsEntity p = participante(EstadoPagoEnum.PENDIENTE, EstadoTransporteEnum.PENDIENTE,
                EstadoGrupoEnum.PENDIENTE, EstadoHospedajeEnum.PENDIENTE);
        p.setEstadoGeneral(EstadoGeneralEnum.INSCRITO);

        service.recalcularYNotificar(p, evento);

        verify(applicationEventPublisher).publishEvent(any(ParticipanteConfirmadoEvent.class));
    }
}
