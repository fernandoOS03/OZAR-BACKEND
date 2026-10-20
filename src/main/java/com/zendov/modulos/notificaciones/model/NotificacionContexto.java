package com.zendov.modulos.notificaciones.model;

import java.util.Map;

import com.zendov.modulos.eventos.entities.EventoEntity;
import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.enums.TipoDisparadorEnum;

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
