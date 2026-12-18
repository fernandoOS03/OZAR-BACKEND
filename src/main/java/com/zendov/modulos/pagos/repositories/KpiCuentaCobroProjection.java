package com.zendov.modulos.pagos.repositories;

import java.math.BigDecimal;

public interface KpiCuentaCobroProjection {
    String getCodigoMoneda();
    BigDecimal getTotalAsignado();
    BigDecimal getTotalAbonado();
    BigDecimal getSaldoPendiente();
    Long getTotalCuentas();
    Long getSinTarifa();
    Long getPendiente();
    Long getParcial();
    Long getCompletado();
    Long getExonerado();
}
