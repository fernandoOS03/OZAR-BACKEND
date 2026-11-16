package com.zendov.modulos.participantes.utils;

import com.zendov.shared.utils.CredentialCodeGenerator;

/**
 * @deprecated Usar {@link CredentialCodeGenerator}.
 *             Este generador se mantiene por compatibilidad temporal y delega en el generador agnóstico.
 */
@Deprecated(since = "1.1.0", forRemoval = true)
public final class CodigoViajeGenerator {

    private CodigoViajeGenerator() {
        // Utility class
    }

    public static String generar() {
        return CredentialCodeGenerator.generar();
    }
}
