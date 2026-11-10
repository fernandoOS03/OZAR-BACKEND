package com.zendov.modulos.pagos.repositories;

import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;

import java.math.BigDecimal;

public interface ResumenArqueoAgregadoProjection {
    String getCodigoMoneda();
    String getNombreCanal();
    TipoTransaccionEnum getTipo();
    EstadoTransaccionEnum getEstado();
    Long getCantidad();
    BigDecimal getTotalMonto();
}
