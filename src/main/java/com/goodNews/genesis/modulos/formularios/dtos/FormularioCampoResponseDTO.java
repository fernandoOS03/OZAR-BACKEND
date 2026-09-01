package com.goodNews.genesis.modulos.formularios.dtos;

import java.util.List;
import java.util.UUID;

import com.goodNews.genesis.modulos.formularios.entities.FormularioCampoEntity;

public record FormularioCampoResponseDTO(
        UUID id,
        String llave,
        String etiqueta,
        String tipo,
        Boolean requerido,
        List<String> opciones,
        Integer orden,
        Boolean esEsencial,
        com.fasterxml.jackson.databind.JsonNode reglasValidacion
) {
    public FormularioCampoResponseDTO(FormularioCampoEntity entity) {
        this(
                entity.getId(),
                entity.getLlave(),
                entity.getEtiqueta(),
                entity.getTipo().name(),
                entity.getRequerido(),
                entity.getOpciones(),
                entity.getOrden(),
                entity.getEsEsencial(),
                entity.getReglasValidacion()
        );
    }
}
