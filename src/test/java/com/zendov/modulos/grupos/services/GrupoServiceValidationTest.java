package com.zendov.modulos.grupos.services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.zendov.core.exceptions.UnprocessableEntityException;
import com.zendov.modulos.eventos.repositories.EventoRepository;
import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;

@ExtendWith(MockitoExtension.class)
class GrupoServiceValidationTest {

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

    private UUID participanteId;
    private UUID grupoId;
    private ParticipantsEntity participante;
    private GrupoEntity grupo;

    @BeforeEach
    void setUp() {
        participanteId = UUID.randomUUID();
        grupoId = UUID.randomUUID();

        grupo = new GrupoEntity();
        grupo.setId(grupoId);
        grupo.setNombre("Grupo Juvenil");
        grupo.setCapacidadMax(3);
        grupo.setGenero("MASCULINO");
        grupo.setEdadMinima(15);
        grupo.setEdadMaxima(25);

        participante = new ParticipantsEntity();
        participante.setId(participanteId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(18).toString());
        participante.setRespuestasDinamicas(respuestas);
    }

    @Test
    void reasignarParticipante_fallaPorCapacidadMaxima() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());

        // 3 alumnos ya en el grupo (alcanzó capacidad 3)
        List<ParticipantsEntity> alumnos = List.of(new ParticipantsEntity(), new ParticipantsEntity(),
                new ParticipantsEntity());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(alumnos);

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));

        assertTrue(ex.getMessage().contains("capacidad máxima"));
    }

    @Test
    void reasignarParticipante_fallaPorGeneroIncompatible() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());

        participante.getRespuestasDinamicas().put("genero", "FEMENINO");

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));

        assertTrue(ex.getMessage().contains("género"));
    }

    @Test
    void reasignarParticipante_fallaPorEdadMenorQueMinima() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());

        // 12 años cuando minimo es 15
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(12).toString());

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));

        assertTrue(ex.getMessage().contains("edad mínima"));
    }

    @Test
    void reasignarParticipante_fallaPorEdadMayorQueMaxima() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());

        // 30 años cuando maximo es 25
        participante.getRespuestasDinamicas().put("fechaNacimiento", LocalDate.now().minusYears(30).toString());

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> grupoService.reasignarParticipante(participanteId, grupoId));

        assertTrue(ex.getMessage().contains("edad máxima"));
    }

    @Test
    void reasignarParticipante_exitoCuandoCumpleTodasLasReglas() {
        when(participantRepository.findById(participanteId)).thenReturn(Optional.of(participante));
        when(grupoRepository.findById(grupoId)).thenReturn(Optional.of(grupo));
        when(grupoRepository.findByMaestroId(participanteId)).thenReturn(Optional.empty());
        when(participantRepository.findByGrupoId(grupoId)).thenReturn(new ArrayList<>());

        assertDoesNotThrow(() -> grupoService.reasignarParticipante(participanteId, grupoId));

        assertEquals(grupo, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).save(participante);
    }
}
