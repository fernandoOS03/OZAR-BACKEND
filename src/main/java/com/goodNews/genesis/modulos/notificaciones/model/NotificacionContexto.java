package com.goodNews.genesis.modulos.notificaciones.model;

import java.util.Map;

import com.goodNews.genesis.modulos.eventos.entities.EventoEntity;
import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.modulos.participantes.entities.ParticipantsEntity;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificacionContexto {

    private ParticipantsEntity participante;
    private EventoEntity evento;
    private TipoDisparadorEnum tipoDisparador;
    private PlantillaNotificacionEntity plantilla;
    private Map<String, String> variables;
}
