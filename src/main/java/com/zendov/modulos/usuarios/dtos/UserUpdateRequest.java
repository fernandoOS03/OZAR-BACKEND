package com.zendov.modulos.usuarios.dtos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DTO para actualización de perfil de usuario.
 * El campo {@code logoUrl} fue eliminado intencionalmente (C-01):
 * el logo solo puede cambiarse mediante el endpoint dedicado de subida de archivo
 * ({@code POST /api/v1/usuarios/{id}/logo}), que valida tipo binario,
 * pertenencia al tenant y gestiona el borrado del archivo anterior de forma segura.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserUpdateRequest(
        String nombre,
        String apellidos,
        String email) {
}
