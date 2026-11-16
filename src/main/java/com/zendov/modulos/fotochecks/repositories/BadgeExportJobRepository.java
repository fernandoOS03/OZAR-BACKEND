package com.zendov.modulos.fotochecks.repositories;

import com.zendov.modulos.fotochecks.entities.BadgeExportJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BadgeExportJobRepository extends JpaRepository<BadgeExportJobEntity, UUID> {
    Optional<BadgeExportJobEntity> findByIdAndEventIdAndTenantId(UUID id, UUID eventId, String tenantId);
}
