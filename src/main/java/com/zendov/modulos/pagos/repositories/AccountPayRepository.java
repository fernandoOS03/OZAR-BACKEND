package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.entities.AccountPayEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AccountPayRepository extends JpaRepository<AccountPayEntity, UUID> {
    Optional<AccountPayEntity> findByParticipanteId(UUID participanteId);
}
