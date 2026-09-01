package com.goodNews.genesis.modulos.correos.dtos;

import com.goodNews.genesis.modulos.correos.entities.PlantillaCorreoEntity;
import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * DTO de salida con todos los campos de una {@code PlantillaCorreoEntity}.
 */
@Data
public class PlantillaCorreoResponseDTO {

    private UUID id;
    private TipoDisparadorEnum tipoDisparador;
    private Boolean activa;
    private String asunto;
    private String cuerpoHtml;
    private Boolean incluirResumen;
    private Boolean incluirPautas;
    private String textoPautas;
    private LocalDateTime fechaActualizacion;

    public PlantillaCorreoResponseDTO(PlantillaCorreoEntity entity) {
        this.id                = entity.getId();
        this.tipoDisparador    = entity.getTipoDisparador();
        this.activa            = entity.getActiva();
        this.asunto            = entity.getAsunto();
        this.cuerpoHtml        = entity.getCuerpoHtml();
        this.incluirResumen    = entity.getIncluirResumen();
        this.incluirPautas     = entity.getIncluirPautas();
        this.textoPautas       = entity.getTextoPautas();
        this.fechaActualizacion = entity.getFechaActualizacion();
    }
}
