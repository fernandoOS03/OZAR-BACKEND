package com.zendov.modulos.auth.dtos;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;

public record UserResponse(
        @JsonProperty(value = "id", required = true) UUID id,
        UUID userId,
        String name,
        String nombre,
        String apellidos,
        String email,
        Integer estado,
        String logoUrl) {
    public UserResponse(UUID userId, String name, String email, Integer estado) {
        this(userId, userId, name, name, null, email, estado, null);
    }

    public UserResponse(UUID userId, String name, String email, Integer estado, String logoUrl) {
        this(userId, userId, name, name, null, email, estado, logoUrl);
    }

    public UserResponse(UUID userId, String name, String nombre, String apellidos, String email, Integer estado, String logoUrl) {
        this(userId, userId, name, nombre, apellidos, email, estado, logoUrl);
    }
}
