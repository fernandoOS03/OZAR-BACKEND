package com.goodNews.genesis.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.goodNews.genesis.core.exceptions.UnprocessableEntityException;
import com.goodNews.genesis.modulos.eventos.repositories.EventoRepository;
import com.goodNews.genesis.modulos.hoteles.entities.HabitacionEntity;
import com.goodNews.genesis.modulos.hoteles.entities.HotelEntity;
import com.goodNews.genesis.modulos.hoteles.repositories.HabitacionRepository;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.modulos.participantes.repositories.ParticipantRepository;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;
import com.goodNews.genesis.shared.enums.EstadoHospedajeEnum;
import com.goodNews.genesis.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class HospedajeServiceValidationTest {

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
    private HotelEntity hotel;

    @BeforeEach
    void setUp() {
        participanteId = UUID.randomUUID();
        habitacionId = UUID.randomUUID();

        hotel = new HotelEntity();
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
    void asignarManual_fallaSiCapacidadAlcanzada() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findById(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(2L); // Capacidad 2

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class, () ->
                hospedajeService.asignarManual(participanteId, habitacionId));

        assertTrue(ex.getMessage().contains("capacidad máxima"));
    }

    @Test
    void asignarManual_fallaSiGeneroIncompatible() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findById(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(0L);

        // Participante femenino tratando de ingresar a habitacion masculina
        participante.getRespuestasDinamicas().put("genero", "FEMENINO");

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class, () ->
                hospedajeService.asignarManual(participanteId, habitacionId));

        assertTrue(ex.getMessage().contains("género"));
    }

    @Test
    void asignarManual_fallaSiEdadMenorQueMinima() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findById(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(0L);

        // 15 años cuando minimo es 18
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(15).toString());

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class, () ->
                hospedajeService.asignarManual(participanteId, habitacionId));

        assertTrue(ex.getMessage().contains("edad mínima"));
    }

    @Test
    void asignarManual_fallaSiEdadMayorQueMaxima() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findById(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(0L);

        // 40 años cuando maximo es 35
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(40).toString());

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class, () ->
                hospedajeService.asignarManual(participanteId, habitacionId));

        assertTrue(ex.getMessage().contains("edad máxima"));
    }

    @Test
    void asignarManual_exitoCuandoCumpleTodosLosRequisitos() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(habitacionRepository.findById(habitacionId)).thenReturn(Optional.of(habitacion));
        when(participantRepository.countByHabitacionId(habitacionId)).thenReturn(1L);

        assertDoesNotThrow(() -> hospedajeService.asignarManual(participanteId, habitacionId));

        assertEquals(habitacion, participante.getHabitacion());
        assertEquals(EstadoHospedajeEnum.ASIGNADO, participante.getEstadoHospedaje());
        verify(participantRepository).save(participante);
    }
}
