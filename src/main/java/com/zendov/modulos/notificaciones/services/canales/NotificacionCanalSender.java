package com.zendov.modulos.notificaciones.services.canales;

import com.zendov.modulos.notificaciones.model.NotificacionContexto;
import com.zendov.shared.enums.CanalNotificacionEnum;

public interface NotificacionCanalSender {

    CanalNotificacionEnum getCanal();

    void enviar(NotificacionContexto contexto);
}
