package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

/**
 * DTO de respuesta al crear un nuevo miembro del Staff.
 * Incluye el PIN en texto plano UNA SOLA VEZ para que el administrador
 * lo comunique al staff. Después, el PIN solo existe encriptado en la BD.
 */
public record CrearStaffResponseDTO(
                UUID staffId,
                String nombreCompleto,
                String documentoIdentidad,
                String pinGenerado, // Se muestra solo en esta respuesta; jamás se vuelve a exponer
                UUID eventoId,
                String eventoNombre) {
}
