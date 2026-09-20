package com.goodNews.genesis.modulos.auth.dtos;

public record AuthResultDTO(
        String token,
        UserResponse user
) {
}
