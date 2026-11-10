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
import java.util.Set;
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
import com.zendov.modulos.grupos.entities.GrupoEntity;
import com.zendov.modulos.grupos.repositories.GrupoRepository;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.modulos.participantes.services.ParticipantStateContextService;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoGrupoEnum;

@ExtendWith(MockitoExtension.class)
class GrupoAsignacionMasivaTest {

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

    @Test
    @DisplayName("M-08: Adquiere advisory lock y asigna grupo con mayor ocupacion disponible en O(G)")
    void asignarGruposMasivo_adquiereLockYAsignaGrupoConMayorOcupacion() {
        UUID partId = UUID.randomUUID();
        ParticipantsEntity participante = new ParticipantsEntity();
        participante.setId(partId);
        participante.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respuestas = new HashMap<>();
        respuestas.put("genero", "MASCULINO");
        respuestas.put("fechaNacimiento", LocalDate.now().minusYears(20).toString());
        participante.setRespuestasDinamicas(respuestas);

        when(participantRepository.findByGrupoIsNull()).thenReturn(List.of(participante));

        GrupoEntity grupoMenorOcupacion = new GrupoEntity();
        grupoMenorOcupacion.setId(UUID.randomUUID());
        grupoMenorOcupacion.setNombre("Grupo Poco Lleno");
        grupoMenorOcupacion.setGenero("MIXTO");
        grupoMenorOcupacion.setEdadMinima(15);
        grupoMenorOcupacion.setEdadMaxima(30);
        grupoMenorOcupacion.setCapacidadMax(5);
        grupoMenorOcupacion.setCriteriosDinamicos(new HashMap<>());
        grupoMenorOcupacion.setParticipantes(Set.of(new ParticipantsEntity()));

        GrupoEntity grupoMayorOcupacion = new GrupoEntity();
        grupoMayorOcupacion.setId(UUID.randomUUID());
        grupoMayorOcupacion.setNombre("Grupo Casi Lleno");
        grupoMayorOcupacion.setGenero("MIXTO");
        grupoMayorOcupacion.setEdadMinima(15);
        grupoMayorOcupacion.setEdadMaxima(30);
        grupoMayorOcupacion.setCapacidadMax(5);
        grupoMayorOcupacion.setCriteriosDinamicos(new HashMap<>());
        grupoMayorOcupacion.setParticipantes(Set.of(new ParticipantsEntity(), new ParticipantsEntity(), new ParticipantsEntity()));

        when(grupoRepository.findAllWithMaestroAndParticipantes())
                .thenReturn(List.of(grupoMenorOcupacion, grupoMayorOcupacion));

        AsignacionResultadoDTO resultado = grupoService.asignarGruposMasivo();

        // 1. Concurrencia: advisory lock por tenant ejecutado
        verify(jdbcTemplate).execute(argThat((String sql) -> sql.contains("asignacion_grupos")));

        // 2. Resultado esperado
        assertEquals(1, resultado.totalAsignados());
        assertEquals(0, resultado.totalSinGrupo());
        assertEquals(grupoMayorOcupacion, participante.getGrupo());
        assertEquals(EstadoGrupoEnum.ASIGNADO, participante.getEstadoGrupo());
        verify(participantRepository).saveAll(List.of(participante));
    }

    @Test
    @DisplayName("M-08: Participante sin fecha de nacimiento o sin genero se agrega a noAsignados sin error")
    void asignarGruposMasivo_datosIncompletos_agregaANoAsignados() {
        ParticipantsEntity pSinFecha = new ParticipantsEntity();
        pSinFecha.setId(UUID.randomUUID());
        pSinFecha.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respSinFecha = new HashMap<>();
        respSinFecha.put("genero", "MASCULINO");
        pSinFecha.setRespuestasDinamicas(respSinFecha);

        ParticipantsEntity pSinGenero = new ParticipantsEntity();
        pSinGenero.setId(UUID.randomUUID());
        pSinGenero.setEstadoGeneral(EstadoGeneralEnum.CONFIRMADO);
        Map<String, Object> respSinGenero = new HashMap<>();
        respSinGenero.put("fechaNacimiento", LocalDate.now().minusYears(20).toString());
        pSinGenero.setRespuestasDinamicas(respSinGenero);

        when(participantRepository.findByGrupoIsNull()).thenReturn(List.of(pSinFecha, pSinGenero));
        when(grupoRepository.findAllWithMaestroAndParticipantes()).thenReturn(new ArrayList<>());

        AsignacionResultadoDTO resultado = grupoService.asignarGruposMasivo();

        assertEquals(0, resultado.totalAsignados());
        assertEquals(2, resultado.totalSinGrupo());
        assertTrue(resultado.sinGrupoIds().contains(pSinFecha.getId()));
        assertTrue(resultado.sinGrupoIds().contains(pSinGenero.getId()));
        verify(participantRepository, never()).saveAll(any());
    }
}
