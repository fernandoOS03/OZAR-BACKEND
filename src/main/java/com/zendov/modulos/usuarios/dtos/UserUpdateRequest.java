package com.zendov.modulos.usuarios.dtos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * DTO para actualización de perfil de usuario.
 * El campo {@code logoUrl} fue eliminado intencionalmente (C-01):
 * el logo solo puede cambiarse mediante el endpoint dedicado de subida de archivo
 * ({@code POST /api/v1/usuarios/{id}/logo}), que valida tipo binario,
 * pertenencia al tenant y gestiona el borrado del archivo anterior de forma segura.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserUpdateRequest(
        @Size(max = 100, message = "El nombre no puede exceder los 100 caracteres") String nombre,
        @Size(max = 100, message = "Los apellidos no pueden exceder los 100 caracteres") String apellidos,
        @Email(message = "El formato del correo electrónico no es válido")
        @Size(max = 150, message = "El correo electrónico no puede exceder los 150 caracteres") String email) {
}
