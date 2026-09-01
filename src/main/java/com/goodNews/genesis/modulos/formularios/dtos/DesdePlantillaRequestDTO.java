package com.goodNews.genesis.modulos.formularios.dtos;

import jakarta.validation.constraints.NotBlank;

/**
 * Solicitud para crear campos en el formulario del evento a partir de una plantilla
 * agrupada por módulo (ej: VIAJES).
 */
public record DesdePlantillaRequestDTO(
        @NotBlank(message = "El módulo es obligatorio (ej: VIAJES).") String modulo) {
}
