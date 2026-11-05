package com.zendov.modulos.pagos.repositories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.pagos.entities.TransaccionEntity;

@Repository
public interface TransaccionRepository extends JpaRepository<TransaccionEntity, UUID> {
    @Query("SELECT t FROM TransaccionEntity t WHERE t.accountPay.id = :accountPayId ORDER BY t.fechaRegistro DESC")
    List<TransaccionEntity> findByAccountPayId(@Param("accountPayId") UUID accountPayId);
}
