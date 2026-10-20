package com.zendov.modulos.pagos.repositories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.pagos.entities.TransaccionEntity;

@Repository
public interface TransaccionRepository extends JpaRepository<TransaccionEntity, UUID> {
    List<TransaccionEntity> findByAccountPayId(UUID accountPayId);
}
