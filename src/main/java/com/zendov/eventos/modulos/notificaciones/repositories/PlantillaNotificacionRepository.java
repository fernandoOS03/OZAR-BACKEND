package com.zendov.eventos.modulos.notificaciones.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.zendov.eventos.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.eventos.shared.enums.CanalNotificacionEnum;
import com.zendov.eventos.shared.enums.TipoDisparadorEnum;

@Repository
public interface PlantillaNotificacionRepository extends JpaRepository<PlantillaNotificacionEntity, UUID> {

    Optional<PlantillaNotificacionEntity> findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum tipo, CanalNotificacionEnum canal);

    List<PlantillaNotificacionEntity> findByTipoDisparador(TipoDisparadorEnum tipo);

    List<PlantillaNotificacionEntity> findByCanalNotificacion(CanalNotificacionEnum canal);

    List<PlantillaNotificacionEntity> findByTipoDisparadorAndActivaTrue(TipoDisparadorEnum tipo);
}
