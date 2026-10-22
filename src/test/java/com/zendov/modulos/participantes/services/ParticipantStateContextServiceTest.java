package com.zendov.modulos.participantes.services;

import com.zendov.modulos.eventos.entities.EventConfiguration;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.strategies.impl.FotocheckStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.GroupStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.HotelStateStrategy;
import com.zendov.modulos.participantes.strategies.impl.PaymentStateStrategy;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;
import com.zendov.shared.enums.EstadoPagoEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ParticipantStateContextServiceTest {

    private ParticipantStateContextService contextService;

    @BeforeEach
    void setUp() {
        contextService = new ParticipantStateContextService(List.of(
                new PaymentStateStrategy(),
                new HotelStateStrategy(),
                new GroupStateStrategy(),
                new FotocheckStateStrategy()),
                org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class),
                org.mockito.Mockito.mock(com.zendov.modulos.eventos.repositories.EventConfigurationRepository.class));
    }

    @Test
    @DisplayName("Evento sin módulos activos (gratuito y sin logística): salta directo a COMPLETADO")
    void testEventoSinModulosSaltaACompletado() {
        EventConfiguration config = EventConfiguration.builder()
                .pagosActivo(false)
                .hotelesActivo(false)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .build();

        ParticipantsEntity participante = new ParticipantsEntity();

        EstadoGeneralEnum estado = contextService.recalcularEstado(participante, config);

        assertEquals(EstadoGeneralEnum.COMPLETADO, estado);
        assertEquals(EstadoGeneralEnum.COMPLETADO, participante.getEstadoGeneral());
    }

    @Test
    @DisplayName("Evento sin pagos y solo con Hoteles: salta a CONFIRMADO y avanza a COMPLETADO al asignarse habitación")
    void testEventoSinPagosConHoteles() {
        EventConfiguration config = EventConfiguration.builder()
                .pagosActivo(false)
                .hotelesActivo(true)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .build();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);

        EstadoGeneralEnum estadoInicial = contextService.recalcularEstado(participante, config);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, estadoInicial);

        participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        EstadoGeneralEnum estadoFinal = contextService.recalcularEstado(participante, config);
        assertEquals(EstadoGeneralEnum.COMPLETADO, estadoFinal);
    }

    @Test
    @DisplayName("Evento sin pagos con Grupos y Fotochecks (Hoteles inactivo): evalúa de forma independiente con Fotocheck en ADMISSION")
    void testEventoSinPagosConGruposYFotochecks() {
        EventConfiguration config = EventConfiguration.builder()
                .pagosActivo(false)
                .hotelesActivo(false)
                .gruposActivo(true)
                .fotochecksActivo(true)
                .build();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoGrupo(EstadoGrupoEnum.PENDIENTE);
        participante.setCodigoViaje(null);

        // Sin código de viaje -> ADMISSION gate retiene en INSCRITO
        assertEquals(EstadoGeneralEnum.INSCRITO, contextService.recalcularEstado(participante, config));

        // Asignado código de viaje pero grupo pendiente -> pasa ADMISSION -> CONFIRMADO
        participante.setCodigoViaje("F1234");
        assertEquals(EstadoGeneralEnum.CONFIRMADO, contextService.recalcularEstado(participante, config));

        // Grupo asignado -> pasa LOGISTICS -> COMPLETADO
        participante.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);
        assertEquals(EstadoGeneralEnum.COMPLETADO, contextService.recalcularEstado(participante, config));
    }

    @Test
    @DisplayName("Evento con Pagos activo y sin logística: retiene en INSCRITO y salta directo a COMPLETADO al pagar")
    void testEventoConPagosSinLogistica() {
        EventConfiguration config = EventConfiguration.builder()
                .pagosActivo(true)
                .hotelesActivo(false)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .build();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);

        assertEquals(EstadoGeneralEnum.INSCRITO, contextService.recalcularEstado(participante, config));

        participante.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        assertEquals(EstadoGeneralEnum.COMPLETADO, contextService.recalcularEstado(participante, config));
    }

    @Test
    @DisplayName("Evento con Pagos y con Hoteles: ciclo completo INSCRITO -> CONFIRMADO -> COMPLETADO")
    void testEventoConPagosYHoteles() {
        EventConfiguration config = EventConfiguration.builder()
                .pagosActivo(true)
                .hotelesActivo(true)
                .gruposActivo(false)
                .fotochecksActivo(false)
                .build();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setEstadoPago(EstadoPagoEnum.PENDIENTE);
        participante.setEstadoHospedaje(EstadoHospedajeEnum.PENDIENTE);

        // Sin pago -> INSCRITO
        assertEquals(EstadoGeneralEnum.INSCRITO, contextService.recalcularEstado(participante, config));

        // Pagado -> CONFIRMADO
        participante.setEstadoPago(EstadoPagoEnum.COMPLETADO);
        assertEquals(EstadoGeneralEnum.CONFIRMADO, contextService.recalcularEstado(participante, config));

        // Asignado hotel -> COMPLETADO
        participante.setEstadoHospedaje(EstadoHospedajeEnum.ASIGNADO);
        assertEquals(EstadoGeneralEnum.COMPLETADO, contextService.recalcularEstado(participante, config));
    }
}
