package com.goodNews.genesis.modulos.eventos.repositories;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;
import java.util.Optional;
import java.util.List;

@Repository
public interface EventoRepository extends JpaRepository<EventoEntity, UUID> {
    boolean existsBySlug(String slug);
    Optional<EventoEntity> findBySlug(String slug);
    Optional<EventoEntity> findByTenantId(String tenantId);
    boolean existsByTenantIdAndActivoTrue(String tenantId);
    List<EventoEntity> findByActivoTrue();
}
