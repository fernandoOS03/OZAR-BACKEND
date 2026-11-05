package com.zendov.modulos.grupos.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.grupos.entities.GrupoEntity;

@Repository
public interface GrupoRepository extends JpaRepository<GrupoEntity, UUID> {

    Optional<GrupoEntity> findByMaestroId(UUID maestroId);

    @Query("SELECT DISTINCT g FROM GrupoEntity g LEFT JOIN FETCH g.maestro LEFT JOIN FETCH g.participantes")
    List<GrupoEntity> findAllWithMaestroAndParticipantes();

    List<GrupoEntity> findByGenero(String genero);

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