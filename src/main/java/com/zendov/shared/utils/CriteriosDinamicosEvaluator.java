package com.zendov.shared.utils;

import java.util.Collection;
import java.util.Map;

/**
 * Utilidad para evaluar la coincidencia entre los criterios dinámicos
 * configurados
 * en un Grupo u Habitación y las respuestas dinámicas de un Participante.
 * soporta valores simples (String, Number, Boolean) y colecciones (Checkboxes,
 * Selects múltiples).
 */
public class CriteriosDinamicosEvaluator {

    public static boolean cumpleCriterios(Map<String, Object> respuestasParticipante,
            Map<String, Object> criteriosRequeridos) {
        if (criteriosRequeridos == null || criteriosRequeridos.isEmpty()) {
            return true;
        }
        if (respuestasParticipante == null || respuestasParticipante.isEmpty()) {
            return false;
        }

        for (Map.Entry<String, Object> entry : criteriosRequeridos.entrySet()) {
            String llave = entry.getKey();
            Object valorEsperado = entry.getValue();

            if (esVacio(valorEsperado)) {
                continue;
            }

            Object valorParticipante = respuestasParticipante.get(llave);
            if (esVacio(valorParticipante)) {
                return false;
            }

            if (!coincidenValores(valorParticipante, valorEsperado)) {
                return false;
            }
        }
        return true;
    }

    private static boolean esVacio(Object val) {
        if (val == null)
            return true;
        if (val instanceof String str)
            return str.trim().isEmpty();
        if (val instanceof Collection<?> col)
            return col.isEmpty();
        return false;
    }

    private static boolean coincidenValores(Object participanteVal, Object esperadoVal) {
        if (participanteVal instanceof Collection<?> pCol && esperadoVal instanceof Collection<?> eCol) {
            return pCol.stream().anyMatch(pItem -> eCol.stream().anyMatch(eItem -> compararIndividual(pItem, eItem)));
        } else if (participanteVal instanceof Collection<?> pCol) {
            return pCol.stream().anyMatch(pItem -> compararIndividual(pItem, esperadoVal));
        } else if (esperadoVal instanceof Collection<?> eCol) {
            return eCol.stream().anyMatch(eItem -> compararIndividual(participanteVal, eItem));
        } else {
            return compararIndividual(participanteVal, esperadoVal);
        }
    }

    private static boolean compararIndividual(Object a, Object b) {
        if (a == null || b == null)
            return false;
        return a.toString().trim().equalsIgnoreCase(b.toString().trim());
    }
}
