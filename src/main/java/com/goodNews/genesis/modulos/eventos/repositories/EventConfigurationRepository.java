package com.goodNews.genesis.modulos.eventos.repositories;

import com.goodNews.genesis.modulos.eventos.entities.EventConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface EventConfigurationRepository extends JpaRepository<EventConfiguration, UUID> {

    Optional<EventConfiguration> findByEventoId(UUID eventoId);

    Optional<EventConfiguration> findByEventoTenantId(String tenantId);
}
