package com.zendov.eventos.shared.dtos;

import java.util.UUID;
import com.zendov.eventos.shared.enums.TipoRecurso;

/**
 * Objeto de transferencia de datos con el resultado de la carga de un archivo a almacenamiento.
 */
public record RespuestaSubidaRecurso(
        String url,
        String nombreOriginal,
        TipoRecurso tipoRecurso,
        UUID usuarioId,
        String mensaje
) {}
