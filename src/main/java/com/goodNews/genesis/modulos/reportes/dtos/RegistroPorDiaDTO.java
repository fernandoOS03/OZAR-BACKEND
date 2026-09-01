package com.goodNews.genesis.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RegistroPorDiaDTO(
    @JsonProperty("fecha") String fecha,
    @JsonProperty("cantidad") long cantidad
) {}
