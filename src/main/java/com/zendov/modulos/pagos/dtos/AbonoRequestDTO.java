package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.UUID;
import com.zendov.shared.enums.MetodoPagoEnum;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotBlank;

public record AbonoRequestDTO(
        @NotNull UUID cuentaId,
        @NotNull @Positive BigDecimal montoIngresado,
        @NotBlank String tipoMoneda,
        MetodoPagoEnum metodoPago,
        String entidadFinanciera,
        String numeroOperacion) {
}
