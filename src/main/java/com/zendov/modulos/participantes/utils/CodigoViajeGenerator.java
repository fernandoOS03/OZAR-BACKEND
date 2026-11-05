package com.zendov.modulos.participantes.utils;

import java.security.SecureRandom;

public final class CodigoViajeGenerator {

	private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	private CodigoViajeGenerator() {
		// Utility class
	}

	public static String generar() {
		StringBuilder sb = new StringBuilder(5);
		for (int i = 0; i < 5; i++) {
			sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
		}
		return sb.toString();
	}
}
