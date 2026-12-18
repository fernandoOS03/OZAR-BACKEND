package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;

public record KpiCuentaCobroDTO(
        String codigoMoneda,
        BigDecimal totalAsignado,
        BigDecimal totalAbonado,
        BigDecimal saldoPendiente,
        Long totalCuentas,
        Long sinTarifa,
        Long pendiente,
        Long parcial,
        Long completado,
        Long exonerado
) {
    public KpiCuentaCobroDTO(
            String codigoMoneda,
            BigDecimal totalAsignado,
            BigDecimal totalAbonado,
            BigDecimal saldoPendiente,
            Long totalCuentas,
            Long sinTarifa
    ) {
        this(codigoMoneda, totalAsignado, totalAbonado, saldoPendiente, totalCuentas, sinTarifa, 0L, 0L, 0L, 0L);
    }

    public KpiCuentaCobroDTO(
            String codigoMoneda,
            BigDecimal totalAsignado,
            BigDecimal totalAbonado,
            BigDecimal saldoPendiente,
            Long totalCuentas
    ) {
        this(codigoMoneda, totalAsignado, totalAbonado, saldoPendiente, totalCuentas, 0L, 0L, 0L, 0L, 0L);
    }
}
