package com.goodNews.genesis.modulos.usuarios.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;

public record UserRegisterRequest(
    @NotBlank(message = "El nombre es obligatorio")
    String nombre,
    
    @NotBlank(message = "Los apellidos son obligatorios")
    String apellidos,

    LocalDate fechaNacimiento,
    
    String genero,

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "Email inválido")
    String email,
    
    @NotBlank(message = "La contraseña es obligatoria")
    String password
) {
}
