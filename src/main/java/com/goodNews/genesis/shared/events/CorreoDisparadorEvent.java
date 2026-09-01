package com.goodNews.genesis.shared.events;

import java.util.UUID;

import org.springframework.context.ApplicationEvent;

import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

/**
 * Evento de aplicación genérico para disparar el envío de correos
 * de forma desacoplada de la transacción de base de datos.
 *
 * <p>Lo publica cualquier servicio que quiera enviar un correo
 * sin mantener la conexión DB abierta mientras espera al SMTP.
 * El listener {@code RegistroCorreoEventListener} lo atiende
 * en fase {@code AFTER_COMMIT}.
 */
public class CorreoDisparadorEvent extends ApplicationEvent {

    private final TipoDisparadorEnum tipoDisparador;
    private final UUID participanteId;
    private final UUID eventoId;

    public CorreoDisparadorEvent(Object source,
                                  TipoDisparadorEnum tipoDisparador,
                                  UUID participanteId,
                                  UUID eventoId) {
        super(source);
        this.tipoDisparador = tipoDisparador;
        this.participanteId = participanteId;
        this.eventoId = eventoId;
    }

    public TipoDisparadorEnum getTipoDisparador() { return tipoDisparador; }
    public UUID getParticipanteId()               { return participanteId; }
    public UUID getEventoId()                     { return eventoId; }
}
