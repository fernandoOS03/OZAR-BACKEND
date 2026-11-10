package com.zendov.modulos.scanner.repositories;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.scanner.dtos.HistorialEscaneoProjection;
import com.zendov.modulos.scanner.entities.EscaneoEntity;

@Repository
public interface EscaneoRepository extends JpaRepository<EscaneoEntity, UUID> {

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s")
    List<EscaneoEntity> findAllWithFetch();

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

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.participante p " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s " +
            "WHERE e.participante.id IN (:participanteIds)")
    List<EscaneoEntity> findByParticipanteIdInAll(@Param("participanteIds") java.util.Collection<UUID> participanteIds);

    @Query("SELECT e FROM EscaneoEntity e " +
            "JOIN FETCH e.participante p " +
            "JOIN FETCH e.beneficio b " +
            "LEFT JOIN FETCH e.staff s " +
            "WHERE e.updatedAt > :since")
    List<EscaneoEntity> findByUpdatedAtAfter(@Param("since") LocalDateTime since);

    long countByEstadoTrue();

    @Query(value = """
                SELECT
                    p.id AS participanteId,
                    COALESCE(p.respuestas_dinamicas->>'nombres', p.respuestas_dinamicas->>'nombre_s', p.respuestas_dinamicas->>'nombre') AS nombres,
                    COALESCE(p.respuestas_dinamicas->>'apellidos', p.respuestas_dinamicas->>'apellido') AS apellidos,
                    COALESCE(p.respuestas_dinamicas->>'nroDocumento', p.respuestas_dinamicas->>'dni') AS nroDocumento,
                    COALESCE(p.respuestas_dinamicas->>'email', p.respuestas_dinamicas->>'correo', p.respuestas_dinamicas->>'correo_electronico') AS email,
                    p.codigo_viaje AS codigoViaje,
                    p.estado_general AS estadoGeneral,
                    b.id AS beneficioId,
                    b.nombre AS beneficioNombre,
                    b.orden AS beneficioOrden,
                    e.id AS escaneoId,
                    e.fecha_escaneo AS fechaEscaneo,
                    s.nombre_completo AS staffNombre
                FROM participantes p
                LEFT JOIN beneficios b ON b.estado = true
                LEFT JOIN escaneos e ON e.participante_id = p.id AND e.beneficio_id = b.id AND e.estado = true
                LEFT JOIN staff s ON e.staff_id = s.id
                WHERE p.deleted_at IS NULL
                ORDER BY p.created_at ASC, b.orden ASC NULLS LAST
            """, nativeQuery = true)
    List<HistorialEscaneoProjection> findHistorialCompleto();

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
                    e.id AS escaneoId,
                    e.fecha_escaneo AS fechaEscaneo
                FROM participantes p
                LEFT JOIN escaneos e ON e.participante_id = p.id AND e.estado = true
                WHERE p.deleted_at IS NULL
                ORDER BY p.created_at ASC
            """, nativeQuery = true)
    List<com.zendov.modulos.scanner.dtos.SyncParticipanteProjection> findSyncParticipantes();
}