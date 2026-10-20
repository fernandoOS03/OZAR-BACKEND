package com.zendov.core.exceptions;

public class ResourceNotFoundException extends RuntimeException {
	public ResourceNotFoundException(String mensaje) {
		super(mensaje);
	}

}
