package com.goodNews.genesis.modulos.participantes.dtos;

import java.time.LocalDateTime;
import com.goodNews.genesis.modulos.viajes.dtos.ViajeData;
import com.goodNews.genesis.shared.enums.MedTransporteEnum;

public record ViajeRegistroDTO(
    Boolean requiereViaje,
    MedTransporteEnum medTransporte,
    String empresaTransporte,
    String nroVuelo,
    LocalDateTime fechaLlegada,
    LocalDateTime fechaIda,
    String boletoUrl,
    String lugarLlegada
) implements ViajeData {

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
