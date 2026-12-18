package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface TarifaConfigRepository extends JpaRepository<TarifaConfigEntity, UUID> {
    @Query("SELECT t FROM TarifaConfigEntity t WHERE (t.fechaInicio IS NULL OR :fechaActual >= t.fechaInicio) AND (t.fechaFin IS NULL OR :fechaActual <= t.fechaFin)")
    List<TarifaConfigEntity> buscarTarifasVigentes(@Param("fechaActual") LocalDate fechaActual);

    Optional<TarifaConfigEntity> findFirstByEsTarifaBaseTrue();
}
