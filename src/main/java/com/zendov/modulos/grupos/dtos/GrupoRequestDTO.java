package com.zendov.modulos.grupos.dtos;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import java.util.UUID;

public record GrupoRequestDTO(

                // Obligatorio: nombre del grupo
                @NotBlank(message = "El nombre del grupo es obligatorio")
                String nombre,

                // Opcionales: solo se aplican como filtro de agrupación si el formulario
                // del evento incluye los campos correspondientes (genero, fechaNacimiento).
                // Si no se envían, el grupo no filtra por ese criterio.
                String genero,
                Integer edadMinima,
                Integer edadMaxima,

                // Si no se envía, se usará el default de 5
                Integer capacidadMax,

                // Opcional: un grupo puede crearse o editarse sin maestro inicial
                UUID maestroId,

                // Criterios dinámicos basados en campos_formulario del evento (ej: pais, sede,
                // categoria, etc.)
                Map<String, Object> criteriosDinamicos

) {
}
