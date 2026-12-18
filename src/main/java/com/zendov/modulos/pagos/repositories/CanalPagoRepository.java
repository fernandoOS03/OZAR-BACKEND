package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.entities.CanalPagoEntity;
import com.zendov.modulos.pagos.enums.TipoMetodoPago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CanalPagoRepository extends JpaRepository<CanalPagoEntity, UUID> {

    @Query("SELECT c FROM CanalPagoEntity c WHERE c.deletedAt IS NULL ORDER BY c.tipo, c.nombre")
    List<CanalPagoEntity> findAllActivos();

    @Query("SELECT c FROM CanalPagoEntity c WHERE c.activo = true AND c.deletedAt IS NULL ORDER BY c.tipo, c.nombre")
    List<CanalPagoEntity> findHabilitados();

    @Query("SELECT c FROM CanalPagoEntity c WHERE c.tipo = :tipo AND c.deletedAt IS NULL ORDER BY c.nombre")
    List<CanalPagoEntity> findByTipo(@Param("tipo") TipoMetodoPago tipo);

    Optional<CanalPagoEntity> findByIdAndDeletedAtIsNull(UUID id);

    boolean existsByTipoAndNombreIgnoreCaseAndDeletedAtIsNull(TipoMetodoPago tipo, String nombre);

    boolean existsByTipoAndNombreIgnoreCaseAndIdNotAndDeletedAtIsNull(TipoMetodoPago tipo, String nombre, UUID id);
}
