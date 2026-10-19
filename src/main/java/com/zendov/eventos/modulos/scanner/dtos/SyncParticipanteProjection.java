package com.zendov.eventos.modulos.scanner.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

public interface SyncParticipanteProjection {
    UUID getParticipanteId();
    String getNombreCompleto();
    String getDocumento();
    String getCorreo();
    UUID getEscaneoId();
    LocalDateTime getFechaEscaneo();
}
