package com.goodNews.genesis.modulos.notificaciones.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

import com.goodNews.genesis.modulos.notificaciones.entities.PlantillaNotificacionEntity;
import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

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
    private String cuerpo;
    private Boolean incluirResumen;
    private Boolean incluirPautas;
    private String textoPautas;
    private Boolean adjuntarBoleto;
    private Boolean incluirEnlaceBoleto;
    private LocalDateTime fechaActualizacion;

    public PlantillaNotificacionResponseDTO(PlantillaNotificacionEntity entity) {
        if (entity != null) {
            this.id = entity.getId();
            this.tipoDisparador = entity.getTipoDisparador();
            this.canalNotificacion = entity.getCanalNotificacion();
            this.activa = entity.getActiva();
            this.asunto = entity.getAsunto();
            this.cuerpo = entity.getCuerpo();
            this.incluirResumen = entity.getIncluirResumen();
            this.incluirPautas = entity.getIncluirPautas();
            this.textoPautas = entity.getTextoPautas();
            this.adjuntarBoleto = entity.getAdjuntarBoleto();
            this.incluirEnlaceBoleto = entity.getIncluirEnlaceBoleto();
            this.fechaActualizacion = entity.getFechaActualizacion();
        }
    }

    public String getCuerpoHtml() {
        return this.cuerpo;
    }

    public void setCuerpoHtml(String cuerpoHtml) {
        this.cuerpo = cuerpoHtml;
    }
}
