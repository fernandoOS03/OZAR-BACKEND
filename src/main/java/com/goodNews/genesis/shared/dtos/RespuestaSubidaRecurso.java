package com.goodNews.genesis.shared.dtos;

import java.util.UUID;
import com.goodNews.genesis.shared.enums.TipoRecurso;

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
