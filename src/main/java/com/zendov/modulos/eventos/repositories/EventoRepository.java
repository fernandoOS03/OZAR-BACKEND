package com.zendov.modulos.eventos.repositories;

import com.zendov.modulos.eventos.entities.EventoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;
import java.util.Optional;
import java.util.List;

@Repository
public interface EventoRepository extends JpaRepository<EventoEntity, UUID> {
    boolean existsBySlug(String slug);

    Optional<EventoEntity> findBySlug(String slug);

    Optional<EventoEntity> findBySlugAndActivoTrue(String slug);

    Optional<EventoEntity> findByTenantId(String tenantId);

    Optional<EventoEntity> findByTenantIdAndActivoTrue(String tenantId);

    Optional<EventoEntity> findByIdAndActivoTrue(UUID id);

    boolean existsByTenantIdAndActivoTrue(String tenantId);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT e FROM EventoEntity e LEFT JOIN FETCH e.configuration WHERE e.activo = true")
    List<EventoEntity> findByActivoTrueWithConfiguration();

    List<EventoEntity> findByActivoTrue();
}
