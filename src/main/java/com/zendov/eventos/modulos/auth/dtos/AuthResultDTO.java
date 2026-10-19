package com.zendov.eventos.modulos.auth.dtos;

public record AuthResultDTO(
        String token,
        UserResponse user
) {
}
