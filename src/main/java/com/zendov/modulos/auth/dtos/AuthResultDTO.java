package com.zendov.modulos.auth.dtos;

public record AuthResultDTO(
                String token,
                UserResponse user) {
}
