package com.zendov.modulos.notificaciones.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaNotificacionResponseDTO {

    private UUID id;
    private TipoDisparadorEnum tipoDisparador;
    private CanalNotificacionEnum canalNotificacion;
    private Boolean activa;
    private String asunto;
    private String cuerpoHtml;
    private Boolean adjuntarBoleto;
    private LocalDateTime fechaActualizacion;

    public PlantillaNotificacionResponseDTO(PlantillaNotificacionEntity entity) {
        if (entity != null) {
            this.id = entity.getId();
            this.tipoDisparador = entity.getTipoDisparador();
            this.canalNotificacion = entity.getCanalNotificacion();
            this.activa = entity.getActiva();
            this.asunto = entity.getAsunto();
            this.cuerpoHtml = entity.getCuerpo();
            this.adjuntarBoleto = entity.getAdjuntarBoleto();
            this.fechaActualizacion = entity.getFechaActualizacion();
        }
    }

    public String getCuerpo() {
        return this.cuerpoHtml;
    }

    public void setCuerpo(String cuerpo) {
        this.cuerpoHtml = cuerpo;
    }
}
