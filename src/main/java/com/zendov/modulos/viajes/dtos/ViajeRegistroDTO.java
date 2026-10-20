package com.zendov.modulos.viajes.dtos;

import java.time.LocalDateTime;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;

public record ViajeRegistroDTO(
        Boolean requiereViaje,
        MedTransporteEnum medTransporte,
        String empresaTransporte,
        String nroVuelo,
        LocalDateTime fechaLlegada,
        LocalDateTime fechaIda,
        String boletoUrl,
        String lugarLlegada) implements ViajeData {

    @Override
    public MedTransporteEnum tipoTransporte() {
        return medTransporte;
    }

    @Override
    public String empresaTransporte() {
        return empresaTransporte;
    }

    @Override
    public String nroVuelo() {
        return nroVuelo;
    }

    @Override
    public LocalDateTime fechaLlegada() {
        return fechaLlegada;
    }

    @Override
    public LocalDateTime fechaIda() {
        return fechaIda;
    }

    @Override
    public String boletoUrl() {
        return boletoUrl;
    }

    @Override
    public String lugarLlegada() {
        return lugarLlegada;
    }
}
