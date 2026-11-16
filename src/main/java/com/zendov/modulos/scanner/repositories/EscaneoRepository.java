package com.zendov.modulos.scanner.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.scanner.entities.EscaneoEntity;

@Repository
public interface EscaneoRepository extends JpaRepository<EscaneoEntity, UUID> {

    @Query("SELECT e FROM EscaneoEntity e " +
            "WHERE e.participante.id = :participanteId AND e.beneficio.id = :beneficioId")
    Optional<EscaneoEntity> findByParticipanteIdAndBeneficioId(
            @Param("participanteId") UUID participanteId,
            @Param("beneficioId") UUID beneficioId);

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s " +
            "WHERE e.participante.id IN (:participanteIds) AND e.estado = true")
    List<EscaneoEntity> findByParticipanteIdIn(@Param("participanteIds") java.util.Collection<UUID> participanteIds);

    @Query(value = """
                SELECT
                    p.id AS participanteId,
                    TRIM(CONCAT(
                        COALESCE(p.respuestas_dinamicas->>'nombres', p.respuestas_dinamicas->>'nombre_s', p.respuestas_dinamicas->>'nombre', ''),
                        ' ',
                        COALESCE(p.respuestas_dinamicas->>'apellidos', p.respuestas_dinamicas->>'apellido', '')
                    )) AS nombreCompleto,
                    COALESCE(p.respuestas_dinamicas->>'nroDocumento', p.respuestas_dinamicas->>'dni', p.identificador) AS documento,
                    COALESCE(p.respuestas_dinamicas->>'email', p.respuestas_dinamicas->>'correo', p.respuestas_dinamicas->>'correo_electronico') AS correo,
                    COUNT(e.id) > 0 AS tieneEscaneo,
                    MAX(e.fecha_escaneo) AS fechaEscaneo
                FROM participantes p
                LEFT JOIN escaneos e
                    ON e.participante_id = p.id
                    AND e.estado = true
                    AND EXISTS (
                        SELECT 1
                        FROM beneficios b
                        WHERE b.id = e.beneficio_id
                          AND b.estado = true
                    )
                WHERE p.deleted_at IS NULL
                    AND p.estado_general IN ('CONFIRMADO', 'COMPLETADO')
                GROUP BY
                    p.id,
                    p.respuestas_dinamicas,
                    p.identificador,
                    p.created_at
                ORDER BY p.created_at ASC
            """, nativeQuery = true)
    List<com.zendov.modulos.scanner.dtos.SyncParticipanteProjection> findSyncParticipantes();
}