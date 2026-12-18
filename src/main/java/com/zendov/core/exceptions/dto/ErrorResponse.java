package com.zendov.core.exceptions.dto;

import java.time.LocalDateTime;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zendov.core.exceptions.ErrorCode;

public record ErrorResponse(
		int status,
		ErrorCode code,
		String error,
		String mensaje,
		LocalDateTime timestamp) {

	public ErrorResponse(int status, String error, String mensaje, LocalDateTime timestamp) {
		this(status, null, error, mensaje, timestamp);
	}

	@JsonProperty("message")
	public String message() {
		return mensaje;
	}
}
