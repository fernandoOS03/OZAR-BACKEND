package com.zendov.eventos.modulos.reportes.dtos;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DataPointDTO(
    @JsonProperty("name") String name,
    @JsonProperty("value") long value
) {}
