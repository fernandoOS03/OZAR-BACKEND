package com.zendov.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.hoteles.repositories.HotelListadoProjection;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class HotelServiceListingTest {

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
    void listarTodos_agregaHabitacionesYOcupacionDesdeProyeccion() {
        UUID hotelId = UUID.randomUUID();
        UUID habitacionId = UUID.randomUUID();
        HotelListadoProjection row = row(hotelId, habitacionId, 3L);
        when(hotelRepository.findAllForListing()).thenReturn(List.of(row));

        var resultado = hotelService.listarTodos();

        assertEquals(1, resultado.size());
        assertEquals(hotelId, resultado.get(0).id());
        assertEquals(1, resultado.get(0).habitaciones().size());
        assertEquals(3, resultado.get(0).habitaciones().get(0).ocupacionActual());
        verify(hotelRepository).findAllForListing();
        verify(hotelRepository, never()).findAll();
        verifyNoInteractions(participantRepository);
    }

    private HotelListadoProjection row(UUID hotelId, UUID habitacionId, Long ocupacion) {
        return new HotelListadoProjection() {
            public UUID getHotelId() {
                return hotelId;
            }

            public String getNombre() {
                return "Hotel";
            }

            public String getDireccion() {
                return "Dirección";
            }

            public UUID getHabitacionId() {
                return habitacionId;
            }

            public String getNumero() {
                return "101";
            }

            public Integer getCapacidadMax() {
                return 4;
            }

            public String getGenero() {
                return "MIXTO";
            }

            public Integer getEdadMinima() {
                return null;
            }

            public Integer getEdadMaxima() {
                return null;
            }

            public Map<String, Object> getCriteriosDinamicos() {
                return Map.of();
            }

            public Long getOcupacionActual() {
                return ocupacion;
            }
        };
    }
}
