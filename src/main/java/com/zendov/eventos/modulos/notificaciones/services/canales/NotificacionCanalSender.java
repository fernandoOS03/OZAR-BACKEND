package com.zendov.eventos.modulos.notificaciones.services.canales;

import com.zendov.eventos.modulos.notificaciones.model.NotificacionContexto;
import com.zendov.eventos.shared.enums.CanalNotificacionEnum;

public interface NotificacionCanalSender {

    CanalNotificacionEnum getCanal();

    void enviar(NotificacionContexto contexto);
}
