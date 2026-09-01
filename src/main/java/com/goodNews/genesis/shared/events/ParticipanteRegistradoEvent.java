package com.goodNews.genesis.shared.events;

import org.springframework.context.ApplicationEvent;
import com.goodNews.genesis.modulos.participantes.dtos.ParticipanteRegistroDTO;
import java.util.UUID;

public class ParticipanteRegistradoEvent extends ApplicationEvent {

    private final UUID participanteId;
    private final ParticipanteRegistroDTO dto;
    private final UUID eventoId; // ID del evento para que los listeners consulten la config

    public ParticipanteRegistradoEvent(Object source, UUID participanteId, ParticipanteRegistroDTO dto, UUID eventoId) {
        super(source);
        this.participanteId = participanteId;
        this.dto = dto;
        this.eventoId = eventoId;
    }

    public UUID getParticipanteId() {
        return participanteId;
    }

    public ParticipanteRegistroDTO getDto() {
        return dto;
    }

    public UUID getEventoId() {
        return eventoId;
    }
}
