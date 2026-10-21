package com.zendov.modulos.notificaciones.services.canales;

import com.zendov.modulos.notificaciones.model.MensajeNotificacion;
import com.zendov.shared.enums.CanalNotificacionEnum;

public interface NotificacionCanalSender {
    CanalNotificacionEnum getCanal();
    void enviar(MensajeNotificacion mensaje);
}
