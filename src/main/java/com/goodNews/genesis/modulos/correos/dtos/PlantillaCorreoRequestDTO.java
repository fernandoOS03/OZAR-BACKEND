package com.goodNews.genesis.modulos.correos.dtos;

import com.goodNews.genesis.shared.enums.TipoDisparadorEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de entrada para crear o actualizar una {@code PlantillaCorreoEntity}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaCorreoRequestDTO {

    @NotNull(message = "El tipo de disparador es obligatorio")
    private TipoDisparadorEnum tipoDisparador;

    @NotNull(message = "El campo 'activa' es obligatorio")
    private Boolean activa;

    @NotBlank(message = "El asunto no puede estar vacío")
    private String asunto;

    @NotBlank(message = "El cuerpo HTML no puede estar vacío")
    private String cuerpoHtml;

    private Boolean incluirResumen;

    private Boolean incluirPautas;

    /** Texto de pautas de asistencia; puede ser HTML parcial. */
    private String textoPautas;
}
