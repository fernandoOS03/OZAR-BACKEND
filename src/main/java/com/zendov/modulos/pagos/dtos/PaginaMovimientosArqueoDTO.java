package com.zendov.modulos.pagos.dtos;

import java.util.List;

public record PaginaMovimientosArqueoDTO(
        List<MovimientoArqueoDTO> contenido,
        int pagina,
        int tamano,
        long totalElementos,
        int totalPaginas,
        ResumenArqueoDTO resumen
) {
}
