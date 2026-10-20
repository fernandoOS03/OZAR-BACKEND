package com.zendov.modulos.participantes.dtos;

import java.util.UUID;

import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.EstadoGeneralEnum;

public record EvaluacionEstadoResponseDTO(
        UUID participanteId,
        String estadoGeneral,
        boolean esCompletado,
        boolean grupoAsignado,
        boolean habitacionAsignada) {
    public EvaluacionEstadoResponseDTO(ParticipantsEntity entity) {
        this(
                entity.getId(),
                entity.getEstadoGeneral() != null ? entity.getEstadoGeneral().name() : null,
                entity.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO,
                entity.getGrupo() != null,
                entity.getHabitacion() != null);
    }
}
