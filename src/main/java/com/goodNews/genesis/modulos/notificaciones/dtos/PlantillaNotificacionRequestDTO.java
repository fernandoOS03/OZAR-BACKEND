package com.goodNews.genesis.modulos.notificaciones.dtos;

import com.goodNews.genesis.shared.enums.CanalNotificacionEnum;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaNotificacionRequestDTO {

    @NotNull(message = "El tipo de disparador es obligatorio")
    private TipoDisparadorEnum tipoDisparador;

    @Builder.Default
    private CanalNotificacionEnum canalNotificacion = CanalNotificacionEnum.EMAIL;

    @Builder.Default
    private Boolean activa = true;

    private String asunto;

    private String cuerpo;

    private Boolean incluirResumen;

    private Boolean incluirPautas;

    private String textoPautas;

    @Builder.Default
    private Boolean adjuntarBoleto = false;

    @Builder.Default
    private Boolean incluirEnlaceBoleto = true;

    public String getCuerpoHtml() {
        return this.cuerpo;
    }

    public void setCuerpoHtml(String cuerpoHtml) {
        this.cuerpo = cuerpoHtml;
    }
}
