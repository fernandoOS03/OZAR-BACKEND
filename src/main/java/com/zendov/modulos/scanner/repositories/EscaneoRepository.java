package com.zendov.modulos.scanner.repositories;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.scanner.dtos.SyncParticipanteProjection;
import com.zendov.modulos.scanner.entities.EscaneoEntity;

@Repository
public interface EscaneoRepository extends JpaRepository<EscaneoEntity, UUID> {

    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(COALESCE(current_schema(), 'public') || ':escaneo:' || :clave))) AS lock_acquired", nativeQuery = true)
    Integer adquirirLockEscaneo(@Param("clave") String clave);

    @Query(value = "SELECT COUNT(*) FROM (SELECT pg_advisory_xact_lock(hashtext(COALESCE(current_schema(), 'public') || ':escaneo:' || clave)) FROM unnest(string_to_array(:clavesCsv, ',')) AS clave ORDER BY clave) AS locks_acquired", nativeQuery = true)
    Integer adquirirLocksEscaneo(@Param("clavesCsv") String clavesCsv);

    @Query("SELECT e FROM EscaneoEntity e " +
            "WHERE e.participante.id = :participanteId AND e.beneficio.id = :beneficioId")
    Optional<EscaneoEntity> findByParticipanteIdAndBeneficioId(
            @Param("participanteId") UUID participanteId,
            @Param("beneficioId") UUID beneficioId);

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s " +
            "WHERE e.participante.id IN (:participanteIds) AND e.estado = true")
    List<EscaneoEntity> findByParticipanteIdIn(@Param("participanteIds") Collection<UUID> participanteIds);

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s " +
            "WHERE e.participante.id IN (:participanteIds)")
    List<EscaneoEntity> findAllByParticipanteIdIn(@Param("participanteIds") Collection<UUID> participanteIds);

    @Query(value = """
                SELECT
                    p.id AS participanteId,
                    TRIM(CONCAT(
                        COALESCE(p.respuestas_dinamicas->>'nombres', p.respuestas_dinamicas->>'nombre_s', p.respuestas_dinamicas->>'nombre', ''),
                        ' ',
                        COALESCE(p.respuestas_dinamicas->>'apellidos', p.respuestas_dinamicas->>'apellido', '')
                    )) AS nombreCompleto,
                    COALESCE(p.respuestas_dinamicas->>'nroDocumento', p.respuestas_dinamicas->>'nro_documento', p.respuestas_dinamicas->>'dni', p.respuestas_dinamicas->>'documento') AS documento,
                    COALESCE(p.respuestas_dinamicas->>'email', p.respuestas_dinamicas->>'correo', p.respuestas_dinamicas->>'correo_electronico') AS correo,
                    FALSE AS tieneEscaneo,
                    NULL AS fechaEscaneo,
                    FALSE AS eliminado
                FROM participantes p
                WHERE p.deleted_at IS NULL
                  AND p.estado_general IN ('CONFIRMADO', 'COMPLETADO')
                ORDER BY p.created_at ASC, p.id ASC
                LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<SyncParticipanteProjection> findSyncParticipantesPaginado(
            @Param("limit") int limit,
            @Param("offset") int offset);

    @Query(value = """
                SELECT
                    p.id AS participanteId,
                    TRIM(CONCAT(
                        COALESCE(p.respuestas_dinamicas->>'nombres', p.respuestas_dinamicas->>'nombre_s', p.respuestas_dinamicas->>'nombre', ''),
                        ' ',
                        COALESCE(p.respuestas_dinamicas->>'apellidos', p.respuestas_dinamicas->>'apellido', '')
                    )) AS nombreCompleto,
                    COALESCE(p.respuestas_dinamicas->>'nroDocumento', p.respuestas_dinamicas->>'nro_documento', p.respuestas_dinamicas->>'dni', p.respuestas_dinamicas->>'documento') AS documento,
                    COALESCE(p.respuestas_dinamicas->>'email', p.respuestas_dinamicas->>'correo', p.respuestas_dinamicas->>'correo_electronico') AS correo,
                    FALSE AS tieneEscaneo,
                    NULL AS fechaEscaneo,
                    (p.deleted_at IS NOT NULL OR p.estado_general NOT IN ('CONFIRMADO', 'COMPLETADO')) AS eliminado
                FROM participantes p
                WHERE p.updated_at >= :since
                   OR EXISTS (
                       SELECT 1
                       FROM escaneos e
                       WHERE e.participante_id = p.id
                         AND e.updated_at >= :since
                   )
                ORDER BY p.updated_at ASC, p.id ASC
                LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<SyncParticipanteProjection> findSyncParticipantesDeltaPaginado(
            @Param("since") LocalDateTime since,
            @Param("limit") int limit,
            @Param("offset") int offset);
}
