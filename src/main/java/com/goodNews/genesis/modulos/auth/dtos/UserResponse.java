package com.goodNews.genesis.modulos.auth.dtos;

import java.util.UUID;

public record UserResponse(
        UUID userId,
        String name,
        String email,
        String rol,
        Integer estado
) {
}
