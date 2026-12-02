package com.zendov.shared.events;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.participantes.dtos.ParticipanteRegistroDTO;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import org.springframework.context.ApplicationEvent;

import java.util.UUID;

public class ParticipanteRegistradoEvent extends ApplicationEvent {

    private final UUID participanteId;
    private final ParticipanteRegistroDTO dto;
    private final UUID eventoId; // ID del evento para que los listeners consulten la config
    private final transient ParticipantsEntity participante;
    private final transient EventoEntity evento;
    private final boolean consolidarEstadoEnOrigen;

    public ParticipanteRegistradoEvent(Object source, UUID participanteId, ParticipanteRegistroDTO dto, UUID eventoId) {
        this(source, participanteId, dto, eventoId, null, null);
    }

    public ParticipanteRegistradoEvent(
            Object source,
            UUID participanteId,
            ParticipanteRegistroDTO dto,
            UUID eventoId,
            ParticipantsEntity participante,
            EventoEntity evento) {
        super(source);
        this.participanteId = participanteId;
        this.dto = dto;
        this.eventoId = eventoId;
        this.participante = participante;
        this.evento = evento;
        this.consolidarEstadoEnOrigen = (participante != null && evento != null);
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

    public ParticipantsEntity getParticipante() {
        return participante;
    }

    public EventoEntity getEvento() {
        return evento;
    }

    public boolean isConsolidarEstadoEnOrigen() {
        return consolidarEstadoEnOrigen;
    }
}
