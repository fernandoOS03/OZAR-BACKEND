package com.zendov.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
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
import com.zendov.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelResponseDTO;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.entities.HotelEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.hoteles.repositories.HotelListadoProjection;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class HotelServiceTest {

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
    @DisplayName("crearHotel con habitaciones: guarda hotel y habitaciones correctamente")
    void crearHotel_conHabitaciones_guardaYRetornaDTO() {
        UUID hotelId = UUID.randomUUID();
        HabitacionRequestDTO hab1 = new HabitacionRequestDTO(
                "101",
                4,
                "MASCULINO",
                18,
                30,
                Map.of("torre", "A")
        );
        HabitacionRequestDTO hab2 = new HabitacionRequestDTO(
                "102",
                2,
                "FEMENINO",
                18,
                30,
                Map.of("torre", "A")
        );
        HotelRequestDTO dto = new HotelRequestDTO("Hotel San Jose", "Av. Principal 123", List.of(hab1, hab2));

        when(hotelRepository.save(any(HotelEntity.class))).thenAnswer(invocation -> {
            HotelEntity h = invocation.getArgument(0);
            h.setId(hotelId);
            return h;
        });

        HotelResponseDTO response = hotelService.crearHotel(dto);

        assertNotNull(response);
        assertEquals(hotelId, response.id());
        assertEquals("Hotel San Jose", response.nombre());
        assertEquals("Av. Principal 123", response.direccion());
        assertEquals(2, response.habitaciones().size());

        verify(hotelRepository).save(any(HotelEntity.class));
        verify(habitacionRepository).saveAll(anyList());
    }

    @Test
    @DisplayName("listarTodos: proyecta hoteles con habitaciones y ocupacion sin hidratar participantes")
    void listarTodos_conProyeccion_exito() {
        UUID hotelId = UUID.randomUUID();
        UUID habId = UUID.randomUUID();

        HotelListadoProjection row = new HotelListadoProjection() {
            public UUID getHotelId() { return hotelId; }
            public String getNombre() { return "Hotel Costa del Sol"; }
            public String getDireccion() { return "Calle 1"; }
            public UUID getHabitacionId() { return habId; }
            public String getNumero() { return "201"; }
            public Integer getCapacidadMax() { return 3; }
            public String getGenero() { return "MIXTO"; }
            public Integer getEdadMinima() { return 10; }
            public Integer getEdadMaxima() { return 25; }
            public Map<String, Object> getCriteriosDinamicos() { return Map.of(); }
            public Long getOcupacionActual() { return 2L; }
        };

        when(hotelRepository.findAllForListing()).thenReturn(List.of(row));

        List<HotelResponseDTO> resultado = hotelService.listarTodos();

        assertNotNull(resultado);
        assertEquals(1, resultado.size());
        HotelResponseDTO hotel = resultado.get(0);
        assertEquals(hotelId, hotel.id());
        assertEquals("Hotel Costa del Sol", hotel.nombre());
        assertEquals(1, hotel.habitaciones().size());
        assertEquals(2L, hotel.habitaciones().get(0).ocupacionActual());

        verify(hotelRepository).findAllForListing();
        verifyNoInteractions(participantRepository);
    }
}
