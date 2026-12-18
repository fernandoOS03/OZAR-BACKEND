package com.zendov.modulos.grupos.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import com.zendov.core.exceptions.BadRequestException;
import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.core.multitenancy.TenantContext;
import com.zendov.core.security.guards.TenantOwnershipGuard;
import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.grupos.dtos.AsignacionResultadoDTO;
import com.zendov.modulos.grupos.dtos.GrupoRequestDTO;
import com.zendov.modulos.grupos.dtos.GrupoResponseDTO;
import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoListadoProjection;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.grupos.repositories.GrupoRepository.GrupoAlumnosCountProjection;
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
    @Mock
    private TenantOwnershipGuard tenantOwnershipGuard;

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

    @AfterEach
    void tearDown() {
        TenantContext.clear();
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
        when(participantRepository.countByGrupoId(grupoId)).thenReturn(3L);
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId)).getMessage().contains("capacidad máxima"));

        // Género incompatible
        when(participantRepository.countByGrupoId(grupoId)).thenReturn(0L);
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
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(List.of(participante));
        GrupoResponseDTO res = grupoService.reasignarParticipante(participanteId, grupoId);
        assertEquals(grupoId, res.id());
        assertEquals(grupo, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).save(participante);
        verify(participantRepository, times(5)).countByGrupoId(grupoId);
        verify(participantRepository, times(1)).findByGrupoId(grupoId);
    }

    @Test
    @DisplayName("asignarGruposMasivo adquiere advisory lock, asigna al grupo más lleno compatible y omite incompatibles")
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

        GrupoEntity grupoMayorOcupacion = new GrupoEntity();
        grupoMayorOcupacion.setId(UUID.randomUUID());
        grupoMayorOcupacion.setNombre("Casi Lleno");
        grupoMayorOcupacion.setGenero("MIXTO");
        grupoMayorOcupacion.setEdadMinima(15);
        grupoMayorOcupacion.setEdadMaxima(30);
        grupoMayorOcupacion.setCapacidadMax(5);
        grupoMayorOcupacion.setCriteriosDinamicos(new HashMap<>());

        GrupoAlumnosCountProjection countMenor = mock(GrupoAlumnosCountProjection.class);
        when(countMenor.getGrupoId()).thenReturn(grupoMenorOcupacion.getId());
        when(countMenor.getAlumnosActuales()).thenReturn(1L);

        GrupoAlumnosCountProjection countMayor = mock(GrupoAlumnosCountProjection.class);
        when(countMayor.getGrupoId()).thenReturn(grupoMayorOcupacion.getId());
        when(countMayor.getAlumnosActuales()).thenReturn(3L);

        when(participantRepository.findByGrupoIsNullAndEstadoGeneralIn(
                List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO)))
                .thenReturn(List.of(participante, pSinFecha));
        when(grupoRepository.findAll()).thenReturn(List.of(grupoMenorOcupacion, grupoMayorOcupacion));
        when(grupoRepository.countAlumnosPorGrupo()).thenReturn(List.of(countMenor, countMayor));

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
        when(participantRepository.countByGrupoId(grupoId)).thenReturn(3L);

        GrupoRequestDTO dto = new GrupoRequestDTO("Grupo A", "MIXTO", 15, 30, 2, null, null);

        assertTrue(assertThrows(BadRequestException.class,
                () -> grupoService.editarGrupo(grupoId, dto))
                .getMessage().contains("capacidad máxima"));
        verify(grupoRepository).findByIdForUpdate(grupoId);
        verify(grupoRepository, never()).save(any());
    }

    @Test
    @DisplayName("crearGrupo adquiere advisory lock, rechaza nombre en blanco y acepta maestro case-insensitive o null en MIXTO")
    void crearGrupo_lockNombreYGeneroMaestro() {
        BadRequestException exBlank = assertThrows(BadRequestException.class,
                () -> grupoService.crearGrupo(new GrupoRequestDTO("   ", "MIXTO", 0, 99, 5, null, Map.of())));
        assertTrue(exBlank.getMessage().contains("obligatorio"));
        verifyNoInteractions(grupoRepository);

        // Maestro con genero=null en grupo MIXTO y luego genero="masculino" en grupo MASCULINO
        ParticipantsEntity maestroSinGenero = new ParticipantsEntity();
        maestroSinGenero.setId(UUID.randomUUID());
        maestroSinGenero.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        maestroSinGenero.setRespuestasDinamicas(new HashMap<>(Map.of("nombres", "Lucia", "apellidos", "Diaz")));

        when(participantRepository.findById(maestroSinGenero.getId())).thenReturn(Optional.of(maestroSinGenero));
        when(grupoRepository.findByMaestroId(maestroSinGenero.getId())).thenReturn(Optional.empty());
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        GrupoResponseDTO resMixto = grupoService.crearGrupo(
                new GrupoRequestDTO("Grupo Mixto", "MIXTO", 0, 99, 5, maestroSinGenero.getId(), Map.of()));
        assertEquals("Lucia Diaz", resMixto.maestroNombre());

        maestro.getRespuestasDinamicas().put("genero", "masculino");
        when(participantRepository.findById(maestroId)).thenReturn(Optional.of(maestro));
        when(grupoRepository.findByMaestroId(maestroId)).thenReturn(Optional.empty());

        GrupoResponseDTO resMasc = grupoService.crearGrupo(
                new GrupoRequestDTO("Grupo Masc", "MASCULINO", 0, 99, 5, maestroId, Map.of()));
        assertEquals("MASCULINO", resMasc.genero());

        verify(jdbcTemplate, times(2)).execute(argThat((String sql) -> sql.contains("asignacion_grupos")));
    }

    @Test
    @DisplayName("editarGrupo adquiere lock, revalida género del maestro actual sin cambio de maestro y excluye al maestro del conteo de cupo")
    void editarGrupo_lockRevalidaGeneroYExcluyeMaestro() {
        UUID grupoId = UUID.randomUUID();
        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Mixto");
        grupo.setGenero("MIXTO");
        grupo.setEdadMinima(0);
        grupo.setEdadMaxima(99);
        grupo.setCapacidadMax(5);
        grupo.setMaestro(maestro);

        maestro.getRespuestasDinamicas().put("genero", "FEMENINO");
        when(grupoRepository.findByIdForUpdate(grupoId)).thenReturn(Optional.of(grupo));

        // Mismo maestroId, cambia género de MIXTO a MASCULINO -> debe fallar
        GrupoRequestDTO cambioGeneroIncompatible = new GrupoRequestDTO("Grupo Mixto", "MASCULINO", 0, 99, 5, maestroId, null);
        assertThrows(BadRequestException.class, () -> grupoService.editarGrupo(grupoId, cambioGeneroIncompatible));
        verify(grupoRepository, never()).save(any());

        // Mismo maestroId, género compatible case-insensitive y capacidadMax=2 con 2 alumnos (excluyendo maestro)
        maestro.getRespuestasDinamicas().put("genero", "masculino");
        when(participantRepository.countByGrupoIdAndIdNot(grupoId, maestroId)).thenReturn(2L);
        when(grupoRepository.save(any(GrupoEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        GrupoRequestDTO okDto = new GrupoRequestDTO("Grupo Editado", "MASCULINO", 0, 99, 2, maestroId, null);
        GrupoResponseDTO res = grupoService.editarGrupo(grupoId, okDto);

        assertEquals("MASCULINO", res.genero());
        assertEquals(2, res.capacidadMax());
        verify(jdbcTemplate, times(2)).execute(argThat((String sql) -> sql.contains("asignacion_grupos")));
        verify(participantRepository).countByGrupoIdAndIdNot(grupoId, maestroId);
        verify(participantRepository, never()).countByGrupoId(any());
    }

    @Test
    @DisplayName("eliminarGrupo adquiere lock, desasigna participantes y recalcula estado general")
    void eliminarGrupo_adquiereLockYRecalcula() {
        UUID grupoId = UUID.randomUUID();
        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Temporal");

        ParticipantsEntity alumno = new ParticipantsEntity();
        alumno.setId(UUID.randomUUID());
        alumno.setGrupo(grupo);
        alumno.setEstadoGrupo(EstadoGrupoEnum.ASIGNADO);

        TenantContext.setCurrentTenant("evento_1");
        EventoEntity evento = new EventoEntity();
        evento.setTenantId("evento_1");

        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(List.of(alumno));
        when(eventoRepository.findByTenantId("evento_1")).thenReturn(Optional.of(evento));

        grupoService.eliminarGrupo(grupoId);

        verify(jdbcTemplate).execute(argThat((String sql) -> sql.contains("asignacion_grupos")));
        assertNull(alumno.getGrupo());
        assertEquals(EstadoGrupoEnum.PENDIENTE, alumno.getEstadoGrupo());
        verify(participantStateContextService).recalcularEstado(alumno, evento);
        verify(participantRepository).saveAll(List.of(alumno));
        verify(grupoRepository).delete(grupo);
    }

    @Test
    @DisplayName("reasignarParticipante rechaza maestro del mismo/otro grupo, alumno duplicado y fechaNacimiento null con filtro de edad")
    void reasignarParticipante_casosBorde() {
        UUID participanteId = UUID.randomUUID();
        UUID grupoId = UUID.randomUUID();
        UUID otroGrupoId = UUID.randomUUID();

        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        participante.setRespuestasDinamicas(new HashMap<>());

        GrupoEntity grupoConFiltroEdad = new GrupoEntity();
        grupoConFiltroEdad.setId(grupoId);
        grupoConFiltroEdad.setNombre("Grupo Con Edad");
        grupoConFiltroEdad.setGenero("MIXTO");
        grupoConFiltroEdad.setEdadMinima(15);
        grupoConFiltroEdad.setEdadMaxima(99);
        grupoConFiltroEdad.setCapacidadMax(5);
        grupoConFiltroEdad.setMaestro(maestro);

        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findByIdForUpdate(grupoId)).thenReturn(Optional.of(grupoConFiltroEdad));

        // 1. Ya es maestro del grupo destino
        GrupoEntity grupoMismoMaestro = new GrupoEntity();
        grupoMismoMaestro.setId(grupoId);
        grupoMismoMaestro.setNombre("Grupo Con Edad");
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.of(grupoMismoMaestro));
        assertTrue(assertThrows(BadRequestException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId))
                .getMessage().contains("ya es maestro del grupo"));

        // 2. Es maestro de otro grupo
        GrupoEntity otroGrupo = new GrupoEntity();
        otroGrupo.setId(otroGrupoId);
        otroGrupo.setNombre("Otro Grupo");
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.of(otroGrupo));
        assertTrue(assertThrows(BadRequestException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId))
                .getMessage().contains("es maestro del grupo 'Otro Grupo'"));

        // 3. Ya es alumno del grupo destino
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        participante.setGrupo(grupoConFiltroEdad);
        assertTrue(assertThrows(BadRequestException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId))
                .getMessage().contains("ya pertenece al grupo"));

        // 4. fechaNacimiento null con filtro de edad (15..99) -> UnprocessableEntityException
        participante.setGrupo(null);
        when(participantRepository.countByGrupoIdAndIdNot(grupoId, maestroId)).thenReturn(1L);
        assertTrue(assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId))
                .getMessage().contains("fecha de nacimiento"));

        // 5. fechaNacimiento null y genero null en grupo MIXTO sin filtro de edad (0..99) -> Éxito
        grupoConFiltroEdad.setEdadMinima(0);
        grupoConFiltroEdad.setEdadMaxima(99);
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(List.of(maestro, participante));

        GrupoResponseDTO res = grupoService.reasignarParticipante(participanteId, grupoId);
        assertEquals(grupoId, res.id());
        assertEquals(1, res.alumnosActuales());
        verify(participantRepository, times(2)).countByGrupoIdAndIdNot(grupoId, maestroId);
    }

    @Test
    @DisplayName("asignarGruposMasivo asigna participantes sin fecha ni género a grupo MIXTO sin filtro de edad y rechaza grupos filtrados")
    void asignarGruposMasivo_aceptaNullEnMixtoSinFiltroEdad() {
        ParticipantsEntity pSinDatos = new ParticipantsEntity();
        pSinDatos.setId(UUID.randomUUID());
        pSinDatos.setEstadoGeneral(EstadoGeneralEnum.COMPLETADO);
        pSinDatos.setRespuestasDinamicas(new HashMap<>());

        GrupoEntity grupoFiltrado = new GrupoEntity();
        grupoFiltrado.setId(UUID.randomUUID());
        grupoFiltrado.setNombre("Solo Masc");
        grupoFiltrado.setGenero("MASCULINO");
        grupoFiltrado.setEdadMinima(0);
        grupoFiltrado.setEdadMaxima(99);
        grupoFiltrado.setCapacidadMax(5);
        grupoFiltrado.setCriteriosDinamicos(new HashMap<>());

        GrupoEntity grupoMixtoAbierto = new GrupoEntity();
        grupoMixtoAbierto.setId(UUID.randomUUID());
        grupoMixtoAbierto.setNombre("Mixto Abierto");
        grupoMixtoAbierto.setGenero("MIXTO");
        grupoMixtoAbierto.setEdadMinima(0);
        grupoMixtoAbierto.setEdadMaxima(99);
        grupoMixtoAbierto.setCapacidadMax(5);
        grupoMixtoAbierto.setCriteriosDinamicos(new HashMap<>());

        when(participantRepository.findByGrupoIsNullAndEstadoGeneralIn(
                List.of(EstadoGeneralEnum.CONFIRMADO, EstadoGeneralEnum.COMPLETADO)))
                .thenReturn(List.of(pSinDatos));
        when(grupoRepository.findAll()).thenReturn(List.of(grupoFiltrado, grupoMixtoAbierto));
        when(grupoRepository.countAlumnosPorGrupo()).thenReturn(List.of());

        AsignacionResultadoDTO resultado = grupoService.asignarGruposMasivo();

        assertEquals(1, resultado.totalAsignados());
        assertEquals(0, resultado.totalSinGrupo());
        assertEquals(grupoMixtoAbierto, pSinDatos.getGrupo());
    }

    @Test
    @DisplayName("assertOwnership protege removerParticipanteDeGrupo y reasignarParticipante")
    void assertOwnership_protegeRemoverYReasignar() {
        ReflectionTestUtils.setField(grupoService, "tenantOwnershipGuard", tenantOwnershipGuard);
        TenantContext.setCurrentTenant("evento_ajeno");
        doThrow(new AccessDeniedException("Acceso denegado"))
                .when(tenantOwnershipGuard).assertCurrentUserOwnsTenant("evento_ajeno");

        UUID grupoId = UUID.randomUUID();
        UUID participanteId = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> grupoService.removerParticipanteDeGrupo(grupoId, participanteId));
        assertThrows(AccessDeniedException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));

        verifyNoInteractions(grupoRepository, participantRepository, jdbcTemplate);
    }

    @Test
    @DisplayName("GrupoResponseDTO.maestroNombre formatea de forma segura y nunca devuelve 'null null'")
    void grupoResponseDTO_maestroNombreNullSafe() {
        GrupoEntity grupo = new GrupoEntity();
        grupo.setId(UUID.randomUUID());
        grupo.setNombre("Grupo Nombres");
        grupo.setGenero("MIXTO");
        grupo.setEdadMinima(0);
        grupo.setEdadMaxima(99);
        grupo.setCapacidadMax(5);

        ParticipantsEntity mSinNombres = new ParticipantsEntity();
        mSinNombres.setId(UUID.randomUUID());
        mSinNombres.setRespuestasDinamicas(new HashMap<>());
        grupo.setMaestro(mSinNombres);

        assertNull(new GrupoResponseDTO(grupo).maestroNombre());
        assertNull(new GrupoResponseDTO(grupo, List.of()).maestroNombre());

        mSinNombres.getRespuestasDinamicas().put("nombres", "  Carlos ");
        assertEquals("Carlos", new GrupoResponseDTO(grupo).maestroNombre());

        mSinNombres.getRespuestasDinamicas().remove("nombres");
        mSinNombres.getRespuestasDinamicas().put("apellidos", " Perez ");
        assertEquals("Perez", new GrupoResponseDTO(grupo).maestroNombre());
    }
}
