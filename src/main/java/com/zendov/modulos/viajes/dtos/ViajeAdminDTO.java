package com.zendov.modulos.viajes.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import com.zendov.shared.enums.EstadoTransporteEnum;

public record ViajeAdminDTO(
    UUID participanteId,
    String nombreCompleto,
    String documento,
    String codigoViaje,
    MedTransporteEnum medioTransporte,
    String empresaTransporte,
    String nroVuelo,
    String lugarLlegada,
    LocalDateTime fechaLlegada,
    LocalDateTime fechaSalida,
    LocalDateTime fechaIda,
    EstadoTransporteEnum estadoTransporte,
    String boletoUrl
) {
    public ViajeAdminDTO(
            UUID participanteId,
            String nombreCompleto,
            String documento,
            String codigoViaje,
            MedTransporteEnum medioTransporte,
            String empresaTransporte,
            String nroVuelo,
            String lugarLlegada,
            LocalDateTime fechaLlegada,
            LocalDateTime fechaSalida,
            EstadoTransporteEnum estadoTransporte,
            String boletoUrl) {
        this(
            participanteId,
            nombreCompleto,
            documento,
            codigoViaje,
            medioTransporte,
            empresaTransporte,
            nroVuelo,
            lugarLlegada,
            fechaLlegada,
            fechaSalida,
            fechaSalida,
            estadoTransporte,
            boletoUrl
        );
    }
}
