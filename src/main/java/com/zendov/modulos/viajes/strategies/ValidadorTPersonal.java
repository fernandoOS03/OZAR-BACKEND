package com.zendov.modulos.viajes.strategies;

import org.springframework.stereotype.Component;

import com.zendov.modulos.viajes.dtos.ViajeData;
import com.zendov.core.exceptions.BadRequestException;
import com.zendov.modulos.viajes.enums.MedTransporteEnum;

@Component
public class ValidadorTPersonal implements ValidadorTransporteStrategy {

	@Override
	public void validar(ViajeData data) {
		if (data.fechaLlegada() == null || data.fechaIda() == null)
			throw new BadRequestException("Todos los datos del viaje son necesarios");
	}

	@Override
	public boolean aplicarPara(MedTransporteEnum tiporansporte) {
		return MedTransporteEnum.INDEPENDIENTE == tiporansporte;

	}

}
