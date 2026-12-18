package com.zendov.modulos.eventos.repositories;

import com.zendov.modulos.eventos.entities.EventoEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;
import java.util.Optional;
import java.util.List;

@Repository
public interface EventoRepository extends JpaRepository<EventoEntity, UUID> {
    boolean existsBySlugOrTenantId(String slug, String tenantId);

    @EntityGraph(attributePaths = "configuration")
    Optional<EventoEntity> findBySlug(String slug);

    @EntityGraph(attributePaths = "configuration")
    Optional<EventoEntity> findByTenantId(String tenantId);

    @Query("SELECT DISTINCT e FROM EventoEntity e LEFT JOIN FETCH e.configuration WHERE e.activo = true")
    List<EventoEntity> findByActivoTrueWithConfiguration();

    @Query("SELECT DISTINCT e FROM EventoEntity e LEFT JOIN FETCH e.configuration WHERE e.activo = true AND e.organizadorId = :org")
    List<EventoEntity> findActivosByOrganizador(@Param("org") UUID organizadorId);

    @Query("SELECT DISTINCT e FROM EventoEntity e LEFT JOIN FETCH e.configuration WHERE e.id = :id AND e.activo = true")
    Optional<EventoEntity> findByIdAndActivoTrueWithConfiguration(@Param("id") UUID id);
}
