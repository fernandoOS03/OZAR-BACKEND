package com.zendov.modulos.grupos.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.grupos.entities.GrupoEntity;

import jakarta.persistence.LockModeType;

@Repository
public interface GrupoRepository extends JpaRepository<GrupoEntity, UUID> {

    interface GrupoAlumnosCountProjection {
        UUID getGrupoId();

        Long getAlumnosActuales();
    }

    @EntityGraph(attributePaths = {"maestro", "maestro.travelInformation", "maestro.accountPay"})
    Optional<GrupoEntity> findById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GrupoEntity g WHERE g.id = :id")
    Optional<GrupoEntity> findByIdForUpdate(@Param("id") UUID id);

    Optional<GrupoEntity> findByMaestroId(UUID maestroId);

    @Query("""
            SELECT g.id AS id,
                   g.nombre AS nombre,
                   g.genero AS genero,
                   g.edadMinima AS edadMinima,
                   g.edadMaxima AS edadMaxima,
                   g.capacidadMax AS capacidadMax,
                   g.criteriosDinamicos AS criteriosDinamicos,
                   m.id AS maestroId,
                   COALESCE(
                       NULLIF(TRIM(CAST(FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'nombres') AS string)), ''),
                       NULLIF(TRIM(CAST(FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'nombre_s') AS string)), ''),
                       NULLIF(TRIM(CAST(FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'nombre') AS string)), '')
                   ) AS maestroNombres,
                   COALESCE(
                       NULLIF(TRIM(CAST(FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'apellidos') AS string)), ''),
                       NULLIF(TRIM(CAST(FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'apellido') AS string)), '')
                   ) AS maestroApellidos,
                   COUNT(p.id) AS alumnosActuales
            FROM GrupoEntity g
            LEFT JOIN g.maestro m
            LEFT JOIN g.participantes p ON (m IS NULL OR p <> m)
            GROUP BY g.id, g.nombre, g.genero, g.edadMinima, g.edadMaxima,
                     g.capacidadMax, m.id, m.respuestasDinamicas
            ORDER BY g.nombre ASC
            """)
    List<GrupoListadoProjection> findAllForListing();

    @Query("""
            SELECT g.id AS grupoId, COUNT(p.id) AS alumnosActuales
            FROM GrupoEntity g
            LEFT JOIN g.maestro m
            LEFT JOIN g.participantes p ON (m IS NULL OR p <> m)
            GROUP BY g.id
            """)
    List<GrupoAlumnosCountProjection> countAlumnosPorGrupo();
}