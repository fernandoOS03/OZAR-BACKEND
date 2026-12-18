package com.zendov.modulos.scanner.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public interface SyncParticipanteProjection {
    UUID getParticipanteId();

    String getNombreCompleto();

    String getDocumento();

    String getCorreo();

    Boolean getTieneEscaneo();

    LocalDateTime getFechaEscaneo();

    default Boolean getEliminado() {
        return false;
    }
}
