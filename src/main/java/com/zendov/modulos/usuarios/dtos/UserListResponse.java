package com.zendov.modulos.usuarios.dtos;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;

public record UserListResponse(
        @JsonProperty(value = "id", required = true) UUID id,
        UUID userId,
        String nombre,
        String apellidos,
        String email,
        Integer estado,
        String logoUrl) {
    public UserListResponse(UUID id, String nombre, String email, Integer estado) {
        this(id, id, nombre, null, email, estado, null);
    }

    public UserListResponse(UUID id, String nombre, String apellidos, String email, Integer estado) {
        this(id, id, nombre, apellidos, email, estado, null);
    }

    public UserListResponse(UUID id, String nombre, String apellidos, String email, Integer estado, String logoUrl) {
        this(id, id, nombre, apellidos, email, estado, logoUrl);
    }

    @JsonProperty("name")
    public String name() {
        if (apellidos != null && !apellidos.isBlank()) {
            return (nombre + " " + apellidos).trim();
        }
        return nombre;
    }
}
