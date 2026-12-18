package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.Map;

public record ResumenArqueoDTO(
        long totalTransacciones,
        long totalAbonosActivos,
        long totalAnuladas,
        Map<String, BigDecimal> totalNetoPorMoneda,
        Map<String, BigDecimal> totalPorCanal,
        Map<String, Long> operacionesPorCanal,
        Map<String, Map<String, BigDecimal>> totalPorCanalYMoneda
) {
    public ResumenArqueoDTO(
            long totalTransacciones,
            long totalAbonosActivos,
            long totalAnuladas,
            Map<String, BigDecimal> totalNetoPorMoneda,
            Map<String, BigDecimal> totalPorCanal,
            Map<String, Long> operacionesPorCanal
    ) {
        this(totalTransacciones, totalAbonosActivos, totalAnuladas, totalNetoPorMoneda, totalPorCanal, operacionesPorCanal, Map.of());
    }

    public ResumenArqueoDTO(
            long totalTransacciones,
            long totalAbonosActivos,
            long totalAnuladas,
            Map<String, BigDecimal> totalNetoPorMoneda,
            Map<String, BigDecimal> totalPorCanal
    ) {
        this(totalTransacciones, totalAbonosActivos, totalAnuladas, totalNetoPorMoneda, totalPorCanal, Map.of(), Map.of());
    }
}
