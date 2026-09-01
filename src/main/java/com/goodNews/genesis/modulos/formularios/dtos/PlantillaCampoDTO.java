package com.goodNews.genesis.modulos.formularios.dtos;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.goodNews.genesis.modulos.formularios.enums.TipoCampoEnum;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlantillaCampoDTO {
    private UUID id;
    private String llave;
    private String etiqueta;
    private TipoCampoEnum tipo;
    private String icono;
    private Boolean requerido;
    private Integer orden;
    private String modulo;
    private JsonNode opciones;
    private JsonNode reglasValidacion;
}
