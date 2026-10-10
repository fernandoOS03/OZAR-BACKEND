package com.goodNews.genesis.core.exceptions.dto;

import java.time.LocalDateTime;
import com.fasterxml.jackson.annotation.JsonProperty;

public record ErrorResponse(
		int status,
		String error,
		String mensaje,
		LocalDateTime timestamp) {

	@JsonProperty("message")
	public String message() {
		return mensaje;
	}
}
