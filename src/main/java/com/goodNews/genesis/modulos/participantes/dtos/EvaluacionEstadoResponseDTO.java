package com.goodNews.genesis.modulos.participantes.dtos;

import java.util.UUID;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.EstadoGeneralEnum;

public record EvaluacionEstadoResponseDTO(
        UUID participanteId,
        String estadoGeneral,
        boolean esCompletado,
        boolean grupoAsignado,
        boolean habitacionAsignada
) {
    public EvaluacionEstadoResponseDTO(ParticipantsEntity entity) {
        this(
                entity.getId(),
                entity.getEstadoGeneral() != null ? entity.getEstadoGeneral().name() : null,
                entity.getEstadoGeneral() == EstadoGeneralEnum.COMPLETADO,
                entity.getGrupo() != null,
                entity.getHabitacion() != null
        );
    }
}
