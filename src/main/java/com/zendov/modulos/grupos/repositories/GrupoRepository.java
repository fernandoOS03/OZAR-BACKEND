package com.zendov.modulos.grupos.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.grupos.entities.GrupoEntity;

@Repository
public interface GrupoRepository extends JpaRepository<GrupoEntity, UUID> {

    @EntityGraph(attributePaths = {"maestro", "maestro.travelInformation", "maestro.accountPay"})
    Optional<GrupoEntity> findById(UUID id);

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
                   FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'nombres') AS maestroNombres,
                   FUNCTION('jsonb_extract_path_text', m.respuestasDinamicas, 'apellidos') AS maestroApellidos,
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
            SELECT DISTINCT g FROM GrupoEntity g
            LEFT JOIN FETCH g.maestro m
            LEFT JOIN FETCH m.travelInformation
            LEFT JOIN FETCH m.accountPay
            LEFT JOIN FETCH g.participantes p
            LEFT JOIN FETCH p.travelInformation
            LEFT JOIN FETCH p.accountPay
            """)
    List<GrupoEntity> findAllWithMaestroAndParticipantes();

    @Query("""
            SELECT g FROM GrupoEntity g
            WHERE (g.genero = :genero OR g.genero = 'MIXTO')
            AND g.edadMinima <= :edad
            AND g.edadMaxima >= :edad
            AND (
                SELECT COUNT(p) FROM ParticipantsEntity p
                WHERE p.grupo = g
                AND (g.maestro IS NULL OR p.id <> g.maestro.id)
            ) < g.capacidadMax
            ORDER BY (
                SELECT COUNT(p) FROM ParticipantsEntity p
                WHERE p.grupo = g
                AND (g.maestro IS NULL OR p.id <> g.maestro.id)
            ) DESC
            """)
    List<GrupoEntity> findGruposDisponibles(@Param("genero") String genero, @Param("edad") int edad);
}