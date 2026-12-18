package com.zendov.modulos.pagos.dtos;

import com.zendov.shared.enums.MonedasEnum;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record TarifaRequestDTO(
        @NotBlank(message = "El nombre de la tarifa es obligatorio") String nombre,

        @NotNull(message = "Debe enviar al menos un precio") java.util.Map<MonedasEnum, BigDecimal> precios,

        LocalDate fechaInicio,

        LocalDate fechaFin,

        boolean esTarifaBase,

        Integer prioridad,

        List<CondicionTarifa> reglasCondicionales,

        String descripcion) {
}
