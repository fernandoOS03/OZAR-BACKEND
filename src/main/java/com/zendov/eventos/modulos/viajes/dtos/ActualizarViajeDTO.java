package com.zendov.eventos.modulos.viajes.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.eventos.modulos.viajes.enums.MedTransporteEnum;

public record ActualizarViajeDTO(
		UUID id,
		MedTransporteEnum tipoTransporte,
		String empresaTransporte,
		String nroVuelo,
		String lugarLlegada,
		LocalDateTime fechaLlegada,
		LocalDateTime fechaIda,
		String boletoUrl) implements ViajeData {

	public ActualizarViajeDTO(
			MedTransporteEnum tipoTransporte,
			String empresaTransporte,
			String nroVuelo,
			LocalDateTime fechaLlegada,
			LocalDateTime fechaIda,
			String boletoUrl,
			String lugarLlegada) {
		this(null, tipoTransporte, empresaTransporte, nroVuelo, lugarLlegada, fechaLlegada, fechaIda, boletoUrl);
	}
}

