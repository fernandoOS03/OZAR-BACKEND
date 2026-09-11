package com.goodNews.genesis.modulos.usuarios.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum EstadoUsuario {
    INACTIVO(0, "Inactivo"),
    ACTIVO(1, "Activo"),
    PENDIENTE(2, "Pendiente de Verificación"),
    BLOQUEADO(3, "Bloqueado");

    private final int codigo;
    private final String descripcion;

    public static EstadoUsuario fromCodigo(int codigo) {
        for (EstadoUsuario estado : values()) {
            if (estado.getCodigo() == codigo) {
                return estado;
            }
        }
        throw new IllegalArgumentException("Código de estado de usuario no válido: " + codigo);
    }
}
