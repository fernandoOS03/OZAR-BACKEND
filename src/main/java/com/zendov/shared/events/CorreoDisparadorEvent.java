package com.zendov.shared.events;

import java.util.UUID;

import org.springframework.context.ApplicationEvent;

import com.zendov.shared.enums.TipoDisparadorEnum;

/**
 * Evento de aplicación genérico para disparar el envío de correos
 * de forma desacoplada de la transacción de base de datos.
 *
 * <p>
 * Lo publica cualquier servicio productor de estado (pagos, viajes, grupos, hoteles)
 * sin mantener la conexión DB abierta mientras espera al SMTP.
 * El listener {@code NotificacionEventListener} lo atiende
 * en fase {@code AFTER_COMMIT}.
 * </p>
 */
public class CorreoDisparadorEvent extends ApplicationEvent {

    private final TipoDisparadorEnum tipoDisparador;
    private final UUID participanteId;
    private final UUID eventoId;
    private final String tenantId;

    public CorreoDisparadorEvent(Object source,
            TipoDisparadorEnum tipoDisparador,
            UUID participanteId,
            UUID eventoId,
            String tenantId) {
        super(source);
        this.tipoDisparador = tipoDisparador;
        this.participanteId = participanteId;
        this.eventoId = eventoId;
        this.tenantId = tenantId;
    }

    /**
     * Constructor de conveniencia sin tenantId (backward-compatible).
     * El listener lo resolverá a partir del eventoId.
     */
    public CorreoDisparadorEvent(Object source,
            TipoDisparadorEnum tipoDisparador,
            UUID participanteId,
            UUID eventoId) {
        this(source, tipoDisparador, participanteId, eventoId, null);
    }

    public TipoDisparadorEnum getTipoDisparador() {
        return tipoDisparador;
    }

    public UUID getParticipanteId() {
        return participanteId;
    }

    public UUID getEventoId() {
        return eventoId;
    }

    public String getTenantId() {
        return tenantId;
    }
}
