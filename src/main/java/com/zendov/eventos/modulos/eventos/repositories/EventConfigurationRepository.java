package com.zendov.eventos.modulos.eventos.repositories;

import com.zendov.eventos.modulos.eventos.entities.EventConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface EventConfigurationRepository extends JpaRepository<EventConfiguration, UUID> {

    Optional<EventConfiguration> findByEventoId(UUID eventoId);

    Optional<EventConfiguration> findByEventoTenantId(String tenantId);
}
