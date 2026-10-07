package com.goodNews.genesis.modulos.usuarios.dtos;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;

public record UserListResponse(
        @JsonProperty(value = "id", required = true)
        UUID id,
        UUID userId,
        String nombre,
        String apellidos,
        String email,
        String rol,
        Integer estado
) {
    public UserListResponse(UUID id, String nombre, String email, Integer estado) {
        this(id, id, nombre, null, email, null, estado);
    }

    public UserListResponse(UUID id, String nombre, String apellidos, String email, String rol, Integer estado) {
        this(id, id, nombre, apellidos, email, rol, estado);
    }
}
