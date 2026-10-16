package com.goodNews.genesis.modulos.notificaciones.services.canales;

import com.goodNews.genesis.modulos.notificaciones.model.NotificacionContexto;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;

public interface NotificacionCanalSender {

    CanalNotificacionEnum getCanal();

    void enviar(NotificacionContexto contexto);
}
