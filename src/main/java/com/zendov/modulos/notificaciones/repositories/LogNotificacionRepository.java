package com.zendov.modulos.notificaciones.repositories;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.zendov.modulos.notificaciones.entities.LogNotificacionEntity;
import com.zendov.modulos.notificaciones.enums.EstadoEnvioNotificacionEnum;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

@Repository
public interface LogNotificacionRepository extends JpaRepository<LogNotificacionEntity, UUID> {

    Optional<LogNotificacionEntity> findByParticipanteIdAndTipoDisparadorAndCanal(
            UUID participanteId,
            TipoDisparadorEnum tipoDisparador,
            CanalNotificacionEnum canal);

    boolean existsByParticipanteIdAndTipoDisparadorAndCanalAndEstadoEnvio(
            UUID participanteId,
            TipoDisparadorEnum tipoDisparador,
            CanalNotificacionEnum canal,
            EstadoEnvioNotificacionEnum estadoEnvio);

    List<LogNotificacionEntity> findByEstadoEnvio(EstadoEnvioNotificacionEnum estadoEnvio);
}
