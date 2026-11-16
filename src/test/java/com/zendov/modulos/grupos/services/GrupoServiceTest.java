package com.zendov.modulos.grupos.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.grupos.dtos.GrupoRequestDTO;
import com.zendov.modulos.grupos.dtos.GrupoResponseDTO;
import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoListadoProjection;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;

@ExtendWith(MockitoExtension.class)
class GrupoServiceTest {

    @Mock
    private GrupoRepository grupoRepository;

    @Mock
    private ParticipantRepository participantRepository;

    @Mock
    private ParticipantStateContextService participantStateContextService;

    @Mock
    private EventoRepository eventoRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private GrupoService grupoService;

    private UUID maestroId;
    private ParticipantsEntity maestro;

    @BeforeEach
    void setUp() {
        maestroId = UUID.randomUUID();
        maestro = new ParticipantsEntity();
        maestro.setId(maestroId);
        maestro.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("nombres", "Carlos");
        respuestas.put("apellidos", "Perez");
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(30).toString());
        maestro.setRespuestasDinamicas(respuestas);
    }

    @Test
    @DisplayName("crearGrupo sin maestro: guarda y retorna DTO correctamente")
    void crearGrupo_sinMaestro_exito() {
        GrupoRequestDTO dto = new GrupoRequestDTO(
                "Grupo Alpha",
                "MASCULINO",
                15,
                25,
                10,
                null,
                Map.of("sede", "LIMA")
        );

        UUID grupoId = UUID.randomUUID();
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(invocation -> {
            GrupoEntity g = invocation.getArgument(0);
            g.setId(grupoId);
            return g;
        });

        GrupoResponseDTO response = grupoService.crearGrupo(dto);

        assertNotNull(response);
        assertEquals(grupoId, response.id());
        assertEquals("Grupo Alpha", response.nombre());
        assertEquals("MASCULINO", response.genero());
        assertEquals(15, response.edadMinima());
        assertEquals(25, response.edadMaxima());
        assertEquals(10, response.capacidadMax());
        assertNull(response.maestroId());
        assertNull(response.maestroNombre());

        verify(grupoRepository).save(any(GrupoEntity.class));
        verifyNoInteractions(participantRepository);
    }

    @Test
    @DisplayName("crearGrupo con maestro válido: asocia maestro, guarda y recalcula estado")
    void crearGrupo_conMaestroValido_exito() {
        GrupoRequestDTO dto = new GrupoRequestDTO(
                "Grupo Beta",
                "MASCULINO",
                18,
                35,
                8,
                maestroId,
                Map.of()
        );

        UUID grupoId = UUID.randomUUID();
        when(participantRepository.findById(maestroId)).thenReturn(Optional.of(maestro));
        when(grupoRepository.findByMaestroId(maestroId)).thenReturn(Optional.empty());
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(invocation -> {
            GrupoEntity g = invocation.getArgument(0);
            g.setId(grupoId);
            return g;
        });

        GrupoResponseDTO response = grupoService.crearGrupo(dto);

        assertNotNull(response);
        assertEquals(grupoId, response.id());
        assertEquals("Grupo Beta", response.nombre());
        assertEquals(maestroId, response.maestroId());
        assertEquals("Carlos Perez", response.maestroNombre());

        assertEquals(EstadoGrupoEnum.ASIGNADO, maestro.getEstadoGrupo());
        verify(participantRepository).save(maestro);
    }

    @Test
    @DisplayName("crearGrupo con edades inválidas: lanza BadRequestException")
    void crearGrupo_edadesInvalidas_lanzaBadRequestException() {
        GrupoRequestDTO dto = new GrupoRequestDTO(
                "Grupo Invalido",
                "MIXTO",
                30,
                20, // min > max
                5,
                null,
                Map.of()
        );

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> grupoService.crearGrupo(dto));

        assertTrue(ex.getMessage().contains("debe ser menor"));
        verifyNoInteractions(grupoRepository);
    }

    @Test
    @DisplayName("crearGrupo con género inválido: lanza BadRequestException")
    void crearGrupo_generoInvalido_lanzaBadRequestException() {
        GrupoRequestDTO dto = new GrupoRequestDTO(
                "Grupo Genero Invalido",
                "DESCONOCIDO",
                10,
                20,
                5,
                null,
                Map.of()
        );

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> grupoService.crearGrupo(dto));

        assertTrue(ex.getMessage().contains("MASCULINO, FEMENINO o MIXTO"));
        verifyNoInteractions(grupoRepository);
    }

    @Test
    @DisplayName("listarGrupos: usa findAllForListing() proyectando alumnosActuales eficientemente")
    void listarGrupos_usaProyeccionEficiente() {
        UUID grupoId = UUID.randomUUID();
        UUID maestroId = UUID.randomUUID();

        GrupoListadoProjection projection = mock(GrupoListadoProjection.class);
        when(projection.getId()).thenReturn(grupoId);
        when(projection.getNombre()).thenReturn("Grupo Proyectado");
        when(projection.getGenero()).thenReturn("MIXTO");
        when(projection.getEdadMinima()).thenReturn(10);
        when(projection.getEdadMaxima()).thenReturn(20);
        when(projection.getCapacidadMax()).thenReturn(6);
        when(projection.getCriteriosDinamicos()).thenReturn(Map.of("clave", "valor"));
        when(projection.getMaestroId()).thenReturn(maestroId);
        when(projection.getMaestroNombres()).thenReturn("Ana");
        when(projection.getMaestroApellidos()).thenReturn("Gomez");
        when(projection.getAlumnosActuales()).thenReturn(4L);

        when(grupoRepository.findAllForListing()).thenReturn(List.of(projection));

        List<GrupoResponseDTO> lista = grupoService.listarGrupos();

        assertNotNull(lista);
        assertEquals(1, lista.size());
        GrupoResponseDTO dto = lista.get(0);
        assertEquals(grupoId, dto.id());
        assertEquals("Grupo Proyectado", dto.nombre());
        assertEquals("MIXTO", dto.genero());
        assertEquals(10, dto.edadMinima());
        assertEquals(20, dto.edadMaxima());
        assertEquals(6, dto.capacidadMax());
        assertEquals(4, dto.alumnosActuales());
        assertEquals(maestroId, dto.maestroId());
        assertEquals("Ana Gomez", dto.maestroNombre());
        assertNull(dto.miembros());

        verify(grupoRepository).findAllForListing();
        verify(grupoRepository, never()).findAllWithMaestroAndParticipantes();
        verifyNoInteractions(participantRepository);
    }

    @Test
    @DisplayName("reasignarParticipante: valida cupos y asigna correctamente")
    void reasignarParticipante_validaCuposYAsigna() {
        UUID participanteId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();

        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Reasignacion");
        grupo.setGenero("MASCULINO");
        grupo.setEdadMinima(15);
        grupo.setEdadMaxima(30);
        grupo.setCapacidadMax(5);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(22).toString());
        participante.setRespuestasDinamicas(respuestas);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());

        GrupoResponseDTO res = grupoService.reasignarParticipante(participanteId, grupoId);

        assertNotNull(res);
        assertEquals(grupoId, res.id());
        assertEquals(grupo, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).save(participante);
    }

    @Test
    @DisplayName("reasignarParticipante: lanza UnprocessableEntityException si cupo está lleno")
    void reasignarParticipante_cupoLleno_lanzaError() {
        UUID participanteId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();

        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Lleno");
        grupo.setGenero("MASCULINO");
        grupo.setCapacidadMax(2);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(List.of(new ParticipantsEntity(), new ParticipantsEntity()));

        assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));
    }
}
