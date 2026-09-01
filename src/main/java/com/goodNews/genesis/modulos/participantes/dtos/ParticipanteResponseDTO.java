package com.goodNews.genesis.modulos.participantes.dtos;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;

public record ParticipanteResponseDTO(
        UUID id,
        String nombres,
        String apellidos,
        String nroDocumento,
        String email,
        String pais,
        String codigoViaje,
        String estadoPago,
        String estadoTransporte,
        String estadoGrupo,
        String estadoHospedaje,
        String estadoGeneral,
        LocalDateTime fechaRegistro,
        Map<String, Object> respuestasDinamicas) {

    public ParticipanteResponseDTO(ParticipantsEntity entity) {
        this(
                entity.getId(),
                entity.getNombres(),
                entity.getApellidos(),
                entity.getIdentificador(),
                entity.getEmail(),
                entity.getPais(),
                entity.getCodigoViaje(),
                entity.getEstadoPago() != null ? entity.getEstadoPago().name() : null,
                entity.getEstadoTransporte() != null ? entity.getEstadoTransporte().name() : null,
                entity.getEstadoGrupo() != null ? entity.getEstadoGrupo().name() : null,
                entity.getEstadoHospedaje() != null ? entity.getEstadoHospedaje().name() : null,
                entity.getEstadoGeneral() != null ? entity.getEstadoGeneral().name() : null,
                entity.getFechaRegistro(),
                entity.getRespuestasDinamicas()
        );
    }
}
