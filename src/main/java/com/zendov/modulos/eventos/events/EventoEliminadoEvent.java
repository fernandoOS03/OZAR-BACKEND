package com.zendov.modulos.eventos.events;

import java.util.UUID;

/**
 * Evento de dominio emitido cuando un evento es eliminado lógicamente (M-24).
 */
public record EventoEliminadoEvent(UUID eventoId, String tenantId) {
}
