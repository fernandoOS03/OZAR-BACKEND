package com.zendov.modulos.grupos.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.grupos.dtos.AsignacionResultadoDTO;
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
    @DisplayName("crearGrupo sin maestro guarda y retorna DTO")
    void crearGrupo_sinMaestro_exito() {
        GrupoRequestDTO dto = new GrupoRequestDTO("Grupo Alpha", "MASCULINO", 15, 25, 10, null, Map.of("sede", "LIMA"));
        UUID grupoId = UUID.randomUUID();
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(inv -> {
            GrupoEntity g = inv.getArgument(0);
            g.setId(grupoId);
            return g;
        });

        GrupoResponseDTO response = grupoService.crearGrupo(dto);

        assertEquals(grupoId, response.id());
        assertEquals("Grupo Alpha", response.nombre());
        assertNull(response.maestroId());
        verifyNoInteractions(participantRepository);
    }

    @Test
    @DisplayName("crearGrupo con maestro válido asocia maestro y actualiza estadoGrupo")
    void crearGrupo_conMaestroValido_exito() {
        GrupoRequestDTO dto = new GrupoRequestDTO("Grupo Beta", "MASCULINO", 18, 35, 8, maestroId, Map.of());
        UUID grupoId = UUID.randomUUID();
        when(participantRepository.findById(maestroId)).thenReturn(Optional.of(maestro));
        when(grupoRepository.findByMaestroId(maestroId)).thenReturn(Optional.empty());
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(inv -> {
            GrupoEntity g = inv.getArgument(0);
            g.setId(grupoId);
            return g;
        });

        GrupoResponseDTO response = grupoService.crearGrupo(dto);

        assertEquals(maestroId, response.maestroId());
        assertEquals("Carlos Perez", response.maestroNombre());
        assertEquals(EstadoGrupoEnum.ASIGNADO, maestro.getEstadoGrupo());
        verify(participantRepository).save(maestro);
    }

    @Test
    @DisplayName("crearGrupo valida rango de edades y género permitido")
    void crearGrupo_validaciones_lanzaBadRequestException() {
        BadRequestException exEdad = assertThrows(BadRequestException.class,
                () -> grupoService.crearGrupo(new GrupoRequestDTO("G", "MIXTO", 30, 20, 5, null, Map.of())));
        assertTrue(exEdad.getMessage().contains("debe ser menor"));

        BadRequestException exGenero = assertThrows(BadRequestException.class,
                () -> grupoService.crearGrupo(new GrupoRequestDTO("G", "DESCONOCIDO", 10, 20, 5, null, Map.of())));
        assertTrue(exGenero.getMessage().contains("MASCULINO, FEMENINO o MIXTO"));
        verifyNoInteractions(grupoRepository);
    }

    @Test
    @DisplayName("listarGrupos usa proyección SQL eficiente sin hidratar participantes")
    void listarGrupos_usaProyeccionEficiente() {
        UUID grupoId = UUID.randomUUID();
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

        assertEquals(1, lista.size());
        assertEquals(4, lista.get(0).alumnosActuales());
        assertEquals("Ana Gomez", lista.get(0).maestroNombre());
        verify(grupoRepository).findAllForListing();
        verify(grupoRepository, never()).findAllWithMaestroAndParticipantes();
        verifyNoInteractions(participantRepository);
    }

    @Test
    @DisplayName("reasignarParticipante valida cupo, género y edades mínima/máxima")
    void reasignarParticipante_validacionesYExito() {
        UUID participanteId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();

        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Juvenil");
        grupo.setCapacidadMax(3);
        grupo.setGenero("MASCULINO");
        grupo.setEdadMinima(15);
        grupo.setEdadMaxima(25);

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(18).toString());
        participante.setRespuestasDinamicas(respuestas);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findByIdForUpdate(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());

        // Capacidad llena
        when(participantRepository.findByGrupoId(grupoId))
                .thenReturn(List.of(new ParticipantsEntity(), new ParticipantsEntity(), new ParticipantsEntity()));
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId)).getMessage().contains("capacidad máxima"));

        // Género incompatible
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());
        participante.getRespuestasDinamicas().put("genero", "FEMENINO");
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId)).getMessage().contains("género"));

        // Edad menor / mayor
        participante.getRespuestasDinamicas().put("genero", "MASCULINO");
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(12).toString());
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId)).getMessage().contains("edad mínima"));

        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(30).toString());
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId)).getMessage().contains("edad máxima"));

        // Éxito
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(20).toString());
        GrupoResponseDTO res = grupoService.reasignarParticipante(participanteId, grupoId);
        assertEquals(grupoId, res.id());
        assertEquals(grupo, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).save(participante);
    }

    @Test
    @DisplayName("asignarGruposMasivo adquiere advisory lock, asigna al grupo más lleno compatible y omite incompletos")
    void asignarGruposMasivo_adquiereLockYAsigna() {
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(UUID.randomUUID());
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        participante.setRespuestasDinamicas(new HashMap<>(Map.of(
                "genero", "MASCULINO",
                "fechaNacimiento", LocalDate.now().minusYears(20).toString())));

        ParticipantsEntity pSinFecha = new ParticipantsEntity();
        pSinFecha.setId(UUID.randomUUID());
        pSinFecha.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        pSinFecha.setRespuestasDinamicas(new HashMap<>(Map.of("genero", "MASCULINO")));

        GrupoEntity grupoMenorOcupacion = new GrupoEntity();
        grupoMenorOcupacion.setId(UUID.randomUUID());
        grupoMenorOcupacion.setNombre("Poco Lleno");
        grupoMenorOcupacion.setGenero("MIXTO");
        grupoMenorOcupacion.setEdadMinima(15);
        grupoMenorOcupacion.setEdadMaxima(30);
        grupoMenorOcupacion.setCapacidadMax(5);
        grupoMenorOcupacion.setCriteriosDinamicos(new HashMap<>());
        grupoMenorOcupacion.setParticipantes(Set.of(new ParticipantsEntity()));

        GrupoEntity grupoMayorOcupacion = new GrupoEntity();
        grupoMayorOcupacion.setId(UUID.randomUUID());
        grupoMayorOcupacion.setNombre("Casi Lleno");
        grupoMayorOcupacion.setGenero("MIXTO");
        grupoMayorOcupacion.setEdadMinima(15);
        grupoMayorOcupacion.setEdadMaxima(30);
        grupoMayorOcupacion.setCapacidadMax(5);
        grupoMayorOcupacion.setCriteriosDinamicos(new HashMap<>());
        grupoMayorOcupacion.setParticipantes(Set.of(new ParticipantsEntity(), new ParticipantsEntity(), new ParticipantsEntity()));

        when(participantRepository.findByGrupoIsNull()).thenReturn(List.of(participante, pSinFecha));
        when(grupoRepository.findAllWithMaestroAndParticipantes())
                .thenReturn(List.of(grupoMenorOcupacion, grupoMayorOcupacion));

        AsignacionResultadoDTO resultado = grupoService.asignarGruposMasivo();

        verify(jdbcTemplate).execute(argThat((String sql) -> sql.contains("asignacion_grupos")));
        assertEquals(1, resultado.totalAsignados());
        assertEquals(1, resultado.totalSinGrupo());
        assertTrue(resultado.sinGrupoIds().contains(pSinFecha.getId()));
        assertEquals(grupoMayorOcupacion, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).saveAll(List.of(participante));
    }

    @Test
    @DisplayName("editarGrupo rechaza reducir capacidadMax por debajo del número de alumnos actuales")
    void editarGrupo_rechazaReducirCapacidadPorDebajoDeAlumnosActuales() {
        UUID grupoId = UUID.randomUUID();
        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo A");
        grupo.setGenero("MIXTO");
        grupo.setEdadMinima(15);
        grupo.setEdadMaxima(30);
        grupo.setCapacidadMax(10);

        when(grupoRepository.findByIdForUpdate(grupoId)).thenReturn(Optional.of(grupo));
        when(participantRepository.findByGrupoId(grupoId))
                .thenReturn(List.of(new ParticipantsEntity(), new ParticipantsEntity(), new ParticipantsEntity()));

        GrupoRequestDTO dto = new GrupoRequestDTO("Grupo A", "MIXTO", 15, 30, 2, null, null);

        assertTrue(assertThrows(BadRequestException.class,
                () -> grupoService.editarGrupo(grupoId, dto))
                .getMessage().contains("capacidad máxima"));
        verify(grupoRepository).findByIdForUpdate(grupoId);
        verify(grupoRepository, never()).save(any());
    }
}
