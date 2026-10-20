package com.zendov.modulos.scanner.dtos;

import java.util.UUID;

/**
 * DTO de respuesta para el login del Staff.
 * Contiene el token JWT y los datos esenciales del staff y su evento asignado.
 */
public record StaffLoginResponseDTO(
                String token,
                StaffInfoDTO staff) {
        public record StaffInfoDTO(
                        UUID staffId,
                        String nombreCompleto,
                        String documentoIdentidad,
                        EventoInfoDTO evento) {
        }

        public record EventoInfoDTO(
                        UUID eventoId,
                        String nombre,
                        String slug,
                        String tenantId) {
        }
}
