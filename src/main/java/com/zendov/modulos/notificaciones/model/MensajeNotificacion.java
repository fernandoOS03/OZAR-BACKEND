package com.zendov.modulos.notificaciones.model;

import com.zendov.shared.enums.CanalNotificacionEnum;

public record MensajeNotificacion(
    CanalNotificacionEnum canal,
    String destinatario,
    String asunto,
    String cuerpoHtml,
    ArchivoAdjunto adjunto // Nullable
) {
    public record ArchivoAdjunto(String nombreArchivo, byte[] contenido, String mimeType) {}
}
