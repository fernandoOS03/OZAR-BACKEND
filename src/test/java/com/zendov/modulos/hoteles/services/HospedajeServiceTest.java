package com.zendov.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.entities.HotelEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;

@ExtendWith(MockitoExtension.class)
class HospedajeServiceTest {

    @Mock
    private HabitacionRepository habitacionRepository;
    @Mock
    private ParticipantRepository participantRepository;
    @Mock
    private EventoRepository eventoRepository;
    @Mock
    private ParticipantStateContextService participantStateContextService;

    @InjectMocks
    private HospedajeService hospedajeService;

    private UUID participanteId;
    private UUID habitacionId;
    private ParticipantsEntity participante;
    private HabitacionEntity habitacion;

    @BeforeEach
    void setUp() {
        participanteId = UUID.randomUUID();
        habitacionId = UUID.randomUUID();

        HotelEntity hotel = new HotelEntity();
        hotel.setId(UUID.randomUUID());
        hotel.setNombre("Hotel Central");

        habitacion = new HabitacionEntity();
        habitacion.setId(habitacionId);
        habitacion.setNumero("101");
        habitacion.setHotel(hotel);
        habitacion.setCapacidadMax(2);
        habitacion.setGenero("MASCULINO");
        habitacion.setEdadMinima(18);
        habitacion.setEdadMaxima(35);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(25).toString());
        participante.setRespuestasDinamicas(respuestas);
    }

    @Test
    @DisplayName("asignarManual valida capacidad, género, edad mínima/máxima y asigna cuando cumple")
    void asignarManual_validacionesYExito() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findByIdForUpdate(habitacionId)).thenReturn(Optional.of(habitacion));

        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(2L);
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> hospedajeService.asignarManual(participanteId, habitacionId)).getMessage().contains("capacidad máxima"));

        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(0L);
        participante.getRespuestasDinamicas().put("genero", "FEMENINO");
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> hospedajeService.asignarManual(participanteId, habitacionId)).getMessage().contains("género"));

        participante.getRespuestasDinamicas().put("genero", "MASCULINO");
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(15).toString());
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> hospedajeService.asignarManual(participanteId, habitacionId)).getMessage().contains("edad mínima"));

        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(40).toString());
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> hospedajeService.asignarManual(participanteId, habitacionId)).getMessage().contains("edad máxima"));

        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(25).toString());
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(1L);
        assertDoesNotThrow(() -> hospedajeService.asignarManual(participanteId, habitacionId));
        assertEquals(habitacion, participante.getHabitacion());
        assertEquals(EstadoHospedajeEnum.ASIGNADO, participante.getEstadoHospedaje());
        verify(participantRepository).save(participante);
    }

    @Test
    @DisplayName("asignarGrupoAHabitacion bloquea habitación y valida género y edad de cada miembro")
    void asignarGrupoAHabitacion_validaGeneroYEdad() {
        UUID grupoId = UUID.randomUUID();
        participante.getRespuestasDinamicas().put("genero", "FEMENINO");

        when(habitacionRepository.findByIdForUpdate(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(java.util.List.of(participante));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(0L);

        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> hospedajeService.asignarGrupoAHabitacion(grupoId, habitacionId))
                .getMessage().contains("género"));
        verify(habitacionRepository).findByIdForUpdate(habitacionId);
    }
}
