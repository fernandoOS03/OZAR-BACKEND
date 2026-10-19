package com.zendov.eventos.modulos.viajes.dtos;

import java.time.LocalDateTime;
import com.zendov.eventos.modulos.viajes.enums.MedTransporteEnum;

public interface ViajeData {
    MedTransporteEnum tipoTransporte();

    String empresaTransporte();

    String nroVuelo();

    LocalDateTime fechaLlegada();

    LocalDateTime fechaIda();

    String boletoUrl();

    String lugarLlegada();
}

