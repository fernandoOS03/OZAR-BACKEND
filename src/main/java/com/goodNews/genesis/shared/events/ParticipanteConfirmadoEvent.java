package com.goodNews.genesis.shared.events;

import org.springframework.context.ApplicationEvent;
import java.util.UUID;

public class ParticipanteConfirmadoEvent extends ApplicationEvent {

    private final UUID participanteId;
    private final boolean requiereBoletos;

    public ParticipanteConfirmadoEvent(Object source, UUID participanteId, boolean requiereBoletos) {
        super(source);
        this.participanteId = participanteId;
        this.requiereBoletos = requiereBoletos;
    }

    public UUID getParticipanteId() {
        return participanteId;
    }

    public boolean isRequiereBoletos() {
        return requiereBoletos;
    }
}
