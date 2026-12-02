package com.zendov.core.exceptions;

/**
 * Excepción lanzada cuando se intenta operar sobre un evento cuyo estado es FINALIZADO.
 * Se mapea a HTTP 403 Forbidden con código {@code ErrorCode.EVENT_FINISHED}.
 */
public class EventFinishedException extends RuntimeException {

    public EventFinishedException(String message) {
        super(message);
    }
}
