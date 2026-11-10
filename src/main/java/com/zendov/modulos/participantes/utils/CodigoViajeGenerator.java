package com.zendov.modulos.participantes.utils;

import java.security.SecureRandom;

public final class CodigoViajeGenerator {

	// C-03: Alfabeto sin caracteres ambiguos (0/O/1/I eliminados) → 32 símbolos.
	// 10 caracteres: 32^10 ≈ 1,1 × 10^15 combinaciones (~50 bits de entropía),
	// lo que eleva el costo de fuerza-bruta de segundos a décadas incluso a
	// velocidades de red.
	private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
	private static final SecureRandom RANDOM = new SecureRandom();

	private CodigoViajeGenerator() {
		// Utility class
	}

	public static String generar() {
		StringBuilder sb = new StringBuilder(10);
		for (int i = 0; i < 10; i++) {
			sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
		}
		return sb.toString();
	}
}
