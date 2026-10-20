package com.zendov.modulos.viajes.strategies;

import com.zendov.modulos.viajes.dtos.ViajeData;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;

public interface ValidadorTransporteStrategy {
	void validar(ViajeData data);

	boolean aplicarPara(MedTransporteEnum tipoTransporte);

}
