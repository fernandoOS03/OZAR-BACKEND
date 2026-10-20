package com.zendov.modulos.scanner.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public interface HistorialEscaneoProjection {
    UUID getParticipanteId();

    String getNombres();

    String getApellidos();

    String getNroDocumento();

    String getEmail();

    String getCodigoViaje();

    String getEstadoGeneral();

    UUID getBeneficioId();

    String getBeneficioNombre();

    Integer getBeneficioOrden();

    UUID getEscaneoId();

    LocalDateTime getFechaEscaneo();

    String getStaffNombre();
}
