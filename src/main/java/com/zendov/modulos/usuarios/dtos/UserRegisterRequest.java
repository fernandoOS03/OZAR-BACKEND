package com.zendov.modulos.usuarios.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UserRegisterRequest(
        @NotBlank(message = "El nombre es obligatorio") String nombre,

        @NotBlank(message = "Los apellidos son obligatorios") String apellidos,

        LocalDate fechaNacimiento,

        String genero,

        @NotBlank(message = "El email es obligatorio") @Email(message = "Email inválido") String email,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(min = 12, max = 128, message = "La contraseña debe tener entre 12 y 128 caracteres")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d\\s]).+$",
                message = "La contraseña debe contener al menos una letra mayúscula, una minúscula, un número y un carácter especial"
        )
        String password) {
}
