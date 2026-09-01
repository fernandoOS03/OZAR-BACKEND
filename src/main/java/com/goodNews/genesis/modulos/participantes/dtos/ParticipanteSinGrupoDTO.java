package com.goodNews.genesis.modulos.participantes.dtos;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;

/**
 * DTO liviano para la lista "Participantes sin grupo".
 * Expone la información básica y sus respuestas dinámicas para validaciones.
 */
public record ParticipanteSinGrupoDTO(
        UUID id,
        String nombres,
        String apellidos,
        String genero,
        LocalDate fechaNacimiento,
        String pais,
        String estadoGeneral,
        Map<String, Object> respuestasDinamicas
) {
    public ParticipanteSinGrupoDTO(ParticipantsEntity e) {
        this(
                e.getId(),
                e.getNombres(),
                e.getApellidos(),
                e.getGenero(),
                e.getFechaNacimiento(),
                e.getPais(),
                e.getEstadoGeneral() != null ? e.getEstadoGeneral().name() : null,
                e.getRespuestasDinamicas()
        );
    }
}
