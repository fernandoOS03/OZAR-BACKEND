package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.UUID;
import com.zendov.shared.enums.MetodoPagoEnum;
import com.zendov.shared.enums.MonedasEnum;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AbonoRequestDTO(
        @NotNull(message = "La cuenta de pago es obligatoria") UUID cuentaId,
        @NotNull(message = "El monto es obligatorio")
        @Positive(message = "El monto debe ser mayor que cero")
        @Digits(integer = 10, fraction = 2, message = "El monto admite hasta 10 enteros y 2 decimales")
        BigDecimal montoIngresado,
        @NotNull(message = "La moneda es obligatoria")
        MonedasEnum tipoMoneda,
        MetodoPagoEnum metodoPago,
        String entidadFinanciera,
        String numeroOperacion,
        UUID canalPagoId) {

    public AbonoRequestDTO(UUID cuentaId, BigDecimal montoIngresado, MonedasEnum tipoMoneda,
                           MetodoPagoEnum metodoPago, String entidadFinanciera, String numeroOperacion) {
        this(cuentaId, montoIngresado, tipoMoneda, metodoPago, entidadFinanciera, numeroOperacion, null);
    }

    public String nroOperacion() {
        return numeroOperacion;
    }
}
