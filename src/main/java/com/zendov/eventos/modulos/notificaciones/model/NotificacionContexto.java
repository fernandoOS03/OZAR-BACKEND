package com.zendov.eventos.modulos.notificaciones.model;

import java.util.Map;

import com.zendov.eventos.modulos.eventos.entities.EventoEntity;
import com.zendov.eventos.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.shared.enums.TipoDisparadorEnum;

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
