package com.zendov.eventos.modulos.viajes.strategies;

import com.zendov.eventos.modulos.viajes.dtos.ViajeData;
import com.zendov.eventos.modulos.viajes.enums.MedTransporteEnum;

public interface ValidadorTransporteStrategy {
	void validar(ViajeData data);

	boolean aplicarPara(MedTransporteEnum tipoTransporte);

}


