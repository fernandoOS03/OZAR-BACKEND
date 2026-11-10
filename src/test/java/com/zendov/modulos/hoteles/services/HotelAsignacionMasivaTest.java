package com.zendov.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.grupos.dtos.AsignacionResultadoDTO;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;

@ExtendWith(MockitoExtension.class)
class HotelAsignacionMasivaTest {

    @Mock
    private HotelRepository hotelRepository;
    @Mock
    private HabitacionRepository habitacionRepository;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;
    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private HotelService hotelService;

    @Test
    @DisplayName("M-08: Adquiere advisory lock y asigna habitacion con menor capacidad restante disponible")
    void asignarHabitacionesMasivo_adquiereLockYAsignaHabitacion() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(partId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(22).toString());
        participante.setRespuestasDinamicas(respuestas);

        when(participantRepository.findByHabitacionIsNull()).thenReturn(List.of(participante));

        HabitacionEntity habA = new HabitacionEntity();
        habA.setId(UUID.randomUUID());
        habA.setNumero("101");
        habA.setGenero("MIXTO");
        habA.setEdadMinima(18);
        habA.setEdadMaxima(35);
        habA.setCapacidadMax(4);
        habA.setCriteriosDinamicos(new HashMap<>());

        HabitacionEntity habB = new HabitacionEntity();
        habB.setId(UUID.randomUUID());
        habB.setNumero("102");
        habB.setGenero("MIXTO");
        habB.setEdadMinima(18);
        habB.setEdadMaxima(35);
        habB.setCapacidadMax(4);
        habB.setCriteriosDinamicos(new HashMap<>());

        when(habitacionRepository.findAll()).thenReturn(List.of(habA, habB));
        List<Object[]> conteos = new ArrayList<>();
        conteos.add(new Object[]{habA.getId(), 2L});
        conteos.add(new Object[]{habB.getId(), 1L});
        when(participantRepository.countParticipantesPorHabitacion()).thenReturn(conteos);

        AsignacionResultadoDTO resultado = hotelService.asignarHabitacionesMasivo();

        // 1. Concurrencia: advisory lock por tenant ejecutado
        verify(jdbcTemplate).execute(argThat((String sql) -> sql.contains("asignacion_habitaciones")));

        // 2. Asigna la habitacion con menor capacidad restante (habA con capacidad restante = 2)
        assertEquals(1, resultado.totalAsignados());
        assertEquals(0, resultado.totalSinGrupo());
        assertEquals(habA, participante.getHabitacion());
        assertEquals(EstadoHospedajeEnum.ASIGNADO, participante.getEstadoHospedaje());
        verify(participantRepository).saveAll(List.of(participante));
    }

    @Test
    @DisplayName("M-08: Participante sin fecha de nacimiento no se evalua como edad 0 y va a noAsignados")
    void asignarHabitacionesMasivo_participanteSinFechaNacimiento_noSeEvaluaComoEdadCero() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participanteSinFecha = new ParticipantsEntity();
        participanteSinFecha.setId(partId);
        participanteSinFecha.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        // fechaNacimiento no esta presente en respuestas
        participanteSinFecha.setRespuestasDinamicas(respuestas);

        when(participantRepository.findByHabitacionIsNull()).thenReturn(List.of(participanteSinFecha));

        HabitacionEntity hab = new HabitacionEntity();
        hab.setId(UUID.randomUUID());
        hab.setNumero("101");
        hab.setGenero("MIXTO");
        hab.setEdadMinima(null);
        hab.setEdadMaxima(25); // Con edad=0 pasaba erroneamente este filtro
        hab.setCapacidadMax(4);
        hab.setCriteriosDinamicos(new HashMap<>());

        when(habitacionRepository.findAll()).thenReturn(List.of(hab));
        when(participantRepository.countParticipantesPorHabitacion()).thenReturn(new ArrayList<>());

        AsignacionResultadoDTO resultado = hotelService.asignarHabitacionesMasivo();

        assertEquals(0, resultado.totalAsignados());
        assertEquals(1, resultado.totalSinGrupo());
        assertTrue(resultado.sinGrupoIds().contains(partId));
        assertNull(participanteSinFecha.getHabitacion());
        verify(participantRepository, never()).saveAll(any());
    }
}
