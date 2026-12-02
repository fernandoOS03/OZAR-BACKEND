package com.zendov.modulos.fotochecks.repositories;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface BadgeParticipantRepository extends Repository<com.zendov.modulos.participantes.entities.ParticipantsEntity, UUID> {

    @Query(value = """
            SELECT p.id AS participant_id,
                   g.nombre AS group_name,
                   h.nombre AS hotel_name,
                   hab.numero AS room_number,
                   COALESCE(p.respuestas_dinamicas, '{}'::jsonb)::text AS dynamic_answers
            FROM participantes p
            LEFT JOIN grupos g ON g.id = p.grupo_id
            LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id
            LEFT JOIN hoteles h ON h.id = hab.hotel_id
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
            ORDER BY p.created_at ASC, p.id ASC
            """, nativeQuery = true)
    List<BadgeParticipantProjection> findAllEligible();

    @Query(value = """
            SELECT p.id AS participant_id,
                   g.nombre AS group_name,
                   h.nombre AS hotel_name,
                   hab.numero AS room_number,
                   COALESCE(p.respuestas_dinamicas, '{}'::jsonb)::text AS dynamic_answers
            FROM participantes p
            LEFT JOIN grupos g ON g.id = p.grupo_id
            LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id
            LEFT JOIN hoteles h ON h.id = hab.hotel_id
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
              AND p.grupo_id = :groupId
            ORDER BY p.created_at ASC, p.id ASC
            """, nativeQuery = true)
    List<BadgeParticipantProjection> findEligibleByGroup(@Param("groupId") UUID groupId);

    @Query(value = """
            SELECT p.id AS participant_id,
                   g.nombre AS group_name,
                   h.nombre AS hotel_name,
                   hab.numero AS room_number,
                   COALESCE(p.respuestas_dinamicas, '{}'::jsonb)::text AS dynamic_answers
            FROM participantes p
            LEFT JOIN grupos g ON g.id = p.grupo_id
            LEFT JOIN habitaciones hab ON hab.id = p.habitacion_id
            LEFT JOIN hoteles h ON h.id = hab.hotel_id
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
              AND p.id IN (:participantIds)
            ORDER BY p.created_at ASC, p.id ASC
            """, nativeQuery = true)
    List<BadgeParticipantProjection> findEligibleByIds(
            @Param("participantIds") List<UUID> participantIds);

    @Query(value = """
            SELECT MAX(p.updated_at)
            FROM participantes p
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
            """, nativeQuery = true)
    java.time.Instant findMaxUpdatedAt();

    @Query(value = """
            SELECT MAX(p.updated_at)
            FROM participantes p
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
              AND p.grupo_id = :groupId
            """, nativeQuery = true)
    java.time.Instant findMaxUpdatedAtByGroup(@Param("groupId") UUID groupId);

    @Query(value = """
            SELECT MAX(p.updated_at)
            FROM participantes p
            WHERE p.deleted_at IS NULL
              AND p.estado_general = 'COMPLETADO'
              AND p.id IN (:participantIds)
            """, nativeQuery = true)
    java.time.Instant findMaxUpdatedAtByIds(@Param("participantIds") List<UUID> participantIds);
}
