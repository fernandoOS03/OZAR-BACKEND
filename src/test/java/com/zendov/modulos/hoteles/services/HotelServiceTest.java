package com.zendov.modulos.hoteles.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.ResourceNotFoundException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.hoteles.dtos.AsignacionHabitacionesResultadoDTO;
import com.zendov.modulos.hoteles.dtos.HabitacionRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelRequestDTO;
import com.zendov.modulos.hoteles.dtos.HotelResponseDTO;
import com.zendov.modulos.hoteles.entities.HabitacionEntity;
import com.zendov.modulos.hoteles.entities.HotelEntity;
import com.zendov.modulos.hoteles.repositories.HabitacionRepository;
import com.zendov.modulos.hoteles.repositories.HotelListadoProjection;
import com.zendov.modulos.hoteles.repositories.HotelRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoHospedajeEnum;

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
    @DisplayName("crearHotel con habitaciones persiste hotel y habitaciones")
    void crearHotel_conHabitaciones_guardaYRetornaDTO() {
        UUID hotelId = UUID.randomUUID();
        HabitacionRequestDTO hab1 = new HabitacionRequestDTO("101", 4, "MASCULINO", 18, 30, Map.of("torre", "A"));
        HabitacionRequestDTO hab2 = new HabitacionRequestDTO("102", 2, "FEMENINO", 18, 30, Map.of("torre", "A"));
        HotelRequestDTO dto = new HotelRequestDTO("Hotel San Jose", "Av. Principal 123", List.of(hab1, hab2));

        when(hotelRepository.save(any(HotelEntity.class))).thenAnswer(inv -> {
            HotelEntity h = inv.getArgument(0);
            h.setId(hotelId);
            return h;
        });

        HotelResponseDTO response = hotelService.crearHotel(dto);

        assertEquals(hotelId, response.id());
        assertEquals("Hotel San Jose", response.nombre());
        assertEquals(2, response.habitaciones().size());
        verify(hotelRepository).save(any(HotelEntity.class));
        verify(habitacionRepository).saveAll(anyList());
    }

    @Test
    @DisplayName("listarTodos usa proyección SQL sin hidratar participantes")
    void listarTodos_conProyeccion_exito() {
        UUID hotelId = UUID.randomUUID();
        UUID habId = UUID.randomUUID();

        HotelListadoProjection row = new HotelListadoProjection() {
            public UUID getHotelId() {
                return hotelId;
            }

            public String getNombre() {
                return "Hotel Costa del Sol";
            }

            public String getDireccion() {
                return "Calle 1";
            }

            public UUID getHabitacionId() {
                return habId;
            }

            public String getNumero() {
                return "201";
            }

            public Integer getCapacidadMax() {
                return 3;
            }

            public String getGenero() {
                return "MIXTO";
            }

            public Integer getEdadMinima() {
                return 10;
            }

            public Integer getEdadMaxima() {
                return 25;
            }

            public Map<String, Object> getCriteriosDinamicos() {
                return Map.of();
            }

            public Long getOcupacionActual() {
                return 2L;
            }
        };

        when(hotelRepository.findAllForListing()).thenReturn(List.of(row));

        List<HotelResponseDTO> resultado = hotelService.listarTodos();

        assertEquals(1, resultado.size());
        assertEquals(2L, resultado.get(0).habitaciones().get(0).ocupacionActual());
        verify(hotelRepository).findAllForListing();
        verify(hotelRepository, never()).findAll();
        verifyNoInteractions(participantRepository);
    }

    @Test
    @DisplayName("asignarHabitacionesMasivo adquiere advisory lock, asigna menor cupo restante y evita edad 0 por defecto")
    void asignarHabitacionesMasivo_adquiereLockYAsigna() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        participante.setRespuestasDinamicas(new HashMap<>(Map.of(
                "genero", "MASCULINO",
                "fechaNacimiento", LocalDate.now().minusYears(22).toString())));

        ParticipantsEntity sinFecha = new ParticipantsEntity();
        sinFecha.setId(UUID.randomUUID());
        sinFecha.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        sinFecha.setRespuestasDinamicas(new HashMap<>(Map.of("genero", "MASCULINO")));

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

        List<ParticipantRepository.HabitacionOcupacionProjection> conteos = List.of(
                proyeccionOcupacion(habA.getId(), 2L),
                proyeccionOcupacion(habB.getId(), 1L));

        when(participantRepository.findByHabitacionIsNullAndEstadoGeneralIn(anyList()))
                .thenReturn(List.of(participante, sinFecha));
        when(habitacionRepository.findAllForUpdate()).thenReturn(List.of(habA, habB));
        when(participantRepository.countParticipantesPorHabitacion()).thenReturn(conteos);

        AsignacionHabitacionesResultadoDTO resultado = hotelService.asignarHabitacionesMasivo();

        verify(jdbcTemplate).execute(argThat((String sql) -> sql.contains("asignacion_habitaciones")));
        assertEquals(1, resultado.totalAsignados());
        assertEquals(1, resultado.totalSinHabitacion());
        assertTrue(resultado.sinHabitacionIds().contains(sinFecha.getId()));
        assertEquals(habA, participante.getHabitacion());
        assertEquals(EstadoHospedajeEnum.ASIGNADO, participante.getEstadoHospedaje());
        verify(participantRepository).saveAll(List.of(participante));
    }

    private ParticipantRepository.HabitacionOcupacionProjection proyeccionOcupacion(UUID habitacionId, Long ocupacion) {
        return new ParticipantRepository.HabitacionOcupacionProjection() {
            @Override
            public UUID getHabitacionId() {
                return habitacionId;
            }

            @Override
            public Long getOcupacionActual() {
                return ocupacion;
            }
        };
    }

    @Test
    @DisplayName("A-09: eliminarHotel bloquea habitaciones y rechaza si hay participantes asignados")
    void eliminarHotel_conHabitacionesOcupadas_rechazaBadRequest() {
        UUID hotelId = UUID.randomUUID();
        HotelEntity hotel = new HotelEntity();
        hotel.setId(hotelId);
        hotel.setNombre("Hotel Central");

        when(hotelRepository.findById(hotelId)).thenReturn(Optional.of(hotel));
        when(habitacionRepository.findByHotelIdForUpdate(hotelId)).thenReturn(List.of());
        when(habitacionRepository.countParticipantesAsignadosByHotelId(hotelId)).thenReturn(3L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> hotelService.eliminarHotel(hotelId));
        assertTrue(ex.getMessage().contains("3 participante(s) asignado(s)"));
        verify(habitacionRepository).findByHotelIdForUpdate(hotelId);
        verify(hotelRepository, never()).delete(any());
        verify(hotelRepository, never()).deleteById(any());
    }

    @Test
    @DisplayName("A-09: eliminarHotel elimina hotel cuando no tiene participantes asignados y lanza 404 si no existe")
    void eliminarHotel_sinOcupacion_eliminaYRechazaNoExistente() {
        UUID missingId = UUID.randomUUID();
        when(hotelRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> hotelService.eliminarHotel(missingId));

        UUID hotelId = UUID.randomUUID();
        HotelEntity hotel = new HotelEntity();
        hotel.setId(hotelId);
        when(hotelRepository.findById(hotelId)).thenReturn(Optional.of(hotel));
        when(habitacionRepository.findByHotelIdForUpdate(hotelId)).thenReturn(List.of());
        when(habitacionRepository.countParticipantesAsignadosByHotelId(hotelId)).thenReturn(0L);

        hotelService.eliminarHotel(hotelId);

        verify(habitacionRepository).findByHotelIdForUpdate(hotelId);
        verify(habitacionRepository).countParticipantesAsignadosByHotelId(hotelId);
        verify(hotelRepository).delete(hotel);
    }
}
