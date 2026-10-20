package com.zendov.shared.events;

import org.springframework.context.ApplicationEvent;
import java.util.UUID;

public class ParticipanteConfirmadoEvent extends ApplicationEvent {

    private final UUID participanteId;
    private final UUID eventoId;
    private final String tenantId;
    private final boolean requiereBoletos;

    public ParticipanteConfirmadoEvent(Object source, UUID participanteId, UUID eventoId, String tenantId,
            boolean requiereBoletos) {
        super(source);
        this.participanteId = participanteId;
        this.eventoId = eventoId;
        this.tenantId = tenantId;
        this.requiereBoletos = requiereBoletos;
    }

    public ParticipanteConfirmadoEvent(Object source, UUID participanteId, boolean requiereBoletos) {
        this(source, participanteId, null, null, requiereBoletos);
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

    public boolean isRequiereBoletos() {
        return requiereBoletos;
    }
}
