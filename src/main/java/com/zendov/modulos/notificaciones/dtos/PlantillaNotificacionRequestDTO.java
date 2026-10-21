package com.zendov.modulos.notificaciones.dtos;

import com.zendov.shared.enums.CanalNotificacionEnum;
import com.zendov.shared.enums.TipoDisparadorEnum;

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

    private String cuerpoHtml;

    @Builder.Default
    private Boolean adjuntarBoleto = false;

    // Compatibilidad si frontend envía 'cuerpo'
    public String getCuerpo() {
        return this.cuerpoHtml;
    }

    public void setCuerpo(String cuerpo) {
        this.cuerpoHtml = cuerpo;
    }
}
