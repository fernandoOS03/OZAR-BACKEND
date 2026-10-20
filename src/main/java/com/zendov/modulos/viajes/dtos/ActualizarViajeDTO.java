package com.zendov.modulos.viajes.dtos;

import java.time.LocalDateTime;
import java.util.UUID;

import com.zendov.modulos.viajes.enums.MedTransporteEnum;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ActualizarViajeDTO(
		UUID id,
		@NotBlank(message = "El número de documento es obligatorio")
		String nroDocumento,
		@NotBlank(message = "El código de viaje es obligatorio")
		String codigoViaje,
		@NotNull(message = "El tipo de transporte es obligatorio")
		MedTransporteEnum tipoTransporte,
		String empresaTransporte,
		String nroVuelo,
		String lugarLlegada,
		LocalDateTime fechaLlegada,
		LocalDateTime fechaIda,
		String boletoUrl) implements ViajeData {

	public ActualizarViajeDTO(
			String nroDocumento,
			String codigoViaje,
			MedTransporteEnum tipoTransporte,
			String empresaTransporte,
			String nroVuelo,
			LocalDateTime fechaLlegada,
			LocalDateTime fechaIda,
			String boletoUrl,
			String lugarLlegada) {
		this(null, nroDocumento, codigoViaje, tipoTransporte, empresaTransporte, nroVuelo, lugarLlegada, fechaLlegada, fechaIda, boletoUrl);
	}

	public ActualizarViajeDTO(
			MedTransporteEnum tipoTransporte,
			String empresaTransporte,
			String nroVuelo,
			LocalDateTime fechaLlegada,
			LocalDateTime fechaIda,
			String boletoUrl,
			String lugarLlegada) {
		this(null, null, null, tipoTransporte, empresaTransporte, nroVuelo, lugarLlegada, fechaLlegada, fechaIda, boletoUrl);
	}

	public ActualizarViajeDTO(
			UUID id,
			MedTransporteEnum tipoTransporte,
			String empresaTransporte,
			String nroVuelo,
			String lugarLlegada,
			LocalDateTime fechaLlegada,
			LocalDateTime fechaIda,
			String boletoUrl) {
		this(id, null, null, tipoTransporte, empresaTransporte, nroVuelo, lugarLlegada, fechaLlegada, fechaIda, boletoUrl);
	}
}
