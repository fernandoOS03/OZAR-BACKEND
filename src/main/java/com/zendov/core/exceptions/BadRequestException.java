package com.zendov.core.exceptions;

public class BadRequestException extends RuntimeException {
	public BadRequestException(String mensaje) {
		super(mensaje);
	}

}
