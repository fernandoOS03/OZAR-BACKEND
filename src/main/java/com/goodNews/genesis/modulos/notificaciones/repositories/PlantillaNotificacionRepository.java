package com.goodNews.genesis.modulos.notificaciones.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

@Repository
public interface PlantillaNotificacionRepository extends JpaRepository<PlantillaNotificacionEntity, UUID> {

    Optional<PlantillaNotificacionEntity> findByTipoDisparadorAndCanalNotificacion(TipoDisparadorEnum tipo, CanalNotificacionEnum canal);

    List<PlantillaNotificacionEntity> findByTipoDisparador(TipoDisparadorEnum tipo);

    List<PlantillaNotificacionEntity> findByCanalNotificacion(CanalNotificacionEnum canal);

    List<PlantillaNotificacionEntity> findByTipoDisparadorAndActivaTrue(TipoDisparadorEnum tipo);
}
