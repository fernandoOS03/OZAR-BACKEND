package com.zendov.eventos.modulos.viajes.strategies;

import org.springframework.stereotype.Component;

import com.zendov.eventos.modulos.viajes.dtos.ViajeData;
import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.modulos.viajes.enums.MedTransporteEnum;

@Component
public class ValidadorAereo implements ValidadorTransporteStrategy {

	@Override
	public void validar(ViajeData data) {

		if (data.empresaTransporte() == null || data.empresaTransporte().isBlank()
				|| data.nroVuelo() == null || data.nroVuelo().isBlank()
				|| data.fechaLlegada() == null
				|| data.fechaIda() == null) {
			throw new BadRequestException("Todos los datos del vuelo son obligatorios");
		}
	}

	@Override
	public boolean aplicarPara(MedTransporteEnum tipoTransporte) {
		return MedTransporteEnum.AEREO == tipoTransporte;
	}

}


