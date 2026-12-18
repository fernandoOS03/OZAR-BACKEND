package com.zendov.modulos.eventos.events;

import java.util.UUID;

/**
 * Evento de dominio emitido cuando la configuración o datos de un evento se actualizan (M-24).
 */
public record EventoActualizadoEvent(UUID eventoId, String tenantId) {
}
