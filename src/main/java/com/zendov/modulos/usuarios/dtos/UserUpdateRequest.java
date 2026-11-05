package com.zendov.modulos.usuarios.dtos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UserUpdateRequest(
        String nombre,
        String apellidos,
        String email,
        String logoUrl) {
}
