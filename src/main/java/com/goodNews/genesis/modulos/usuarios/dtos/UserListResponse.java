package com.goodNews.genesis.modulos.usuarios.dtos;

import java.util.UUID;

public record UserListResponse(
        UUID id,
        String nombre,
        String email,
        Integer estado
) {
}
