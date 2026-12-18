package com.zendov.modulos.reportes.dtos;

import com.zendov.modulos.pagos.enums.EstadoTransaccionEnum;
import com.zendov.modulos.pagos.enums.TipoTransaccionEnum;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.EstadoGeneralEnum;
import com.zendov.shared.enums.EstadoPagoEnum;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record FiltroReporteRequest(
        String search,
        List<EstadoGeneralEnum> estadosGenerales,
        List<EstadoPagoEnum> estadosPago,
        Boolean sinTarifa,
        TipoTransaccionEnum tipoTransaccion,
        EstadoTransaccionEnum estadoTransaccion,
        UUID grupoId,
        Boolean sinGrupo,
        UUID hotelId,
        Boolean sinHabitacion,
        UUID beneficioId,
        MedTransporteEnum medioTransporte,
        LocalDate fechaDesde,
        LocalDate fechaHasta,
        List<String> columnas
) {
}
