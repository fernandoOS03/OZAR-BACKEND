package com.zendov.modulos.pagos.services;

import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class TarifaEvaluatorService {

    public TarifaConfigEntity evaluarTarifa(ParticipantsEntity participante, List<TarifaConfigEntity> tarifas) {
        if (tarifas == null || tarifas.isEmpty()) {
            return null;
        }

        Map<String, Object> respuestas = participante.getRespuestasDinamicas();

        // Sort by priority (higher number = higher priority)
        tarifas.sort(Comparator.comparingInt(TarifaConfigEntity::getPrioridad).reversed());

        for (TarifaConfigEntity tarifa : tarifas) {
            if (tarifa.isEsTarifaBase())
                continue; // We evaluate the base tariff last if no rules match

            if (cumpleCondiciones(respuestas, tarifa.getReglasCondicionales())) {
                return tarifa;
            }
        }

        // If no specific rule matched, return the base tariff
        return tarifas.stream().filter(TarifaConfigEntity::isEsTarifaBase).findFirst().orElse(null);
    }

    private boolean cumpleCondiciones(Map<String, Object> respuestas, List<CondicionTarifa> reglas) {
        if (reglas == null || reglas.isEmpty()) {
            return false; // If a non-base tariff has no rules, it's considered invalid/unmatchable
        }

        for (CondicionTarifa regla : reglas) {
            if (!evaluarRegla(respuestas, regla)) {
                return false; // All rules must match (AND condition)
            }
        }
        return true;
    }

    private boolean evaluarRegla(Map<String, Object> respuestas, CondicionTarifa regla) {
        if (respuestas == null || regla == null || regla.getCampo() == null)
            return false;
        Object valorRespuesta = respuestas.get(regla.getCampo());
        if (valorRespuesta == null) {
            for (Map.Entry<String, Object> entry : respuestas.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(regla.getCampo())) {
                    valorRespuesta = entry.getValue();
                    break;
                }
            }
        }
        if (valorRespuesta == null)
            return false;

        String valorEsperado = regla.getValor();
        String valorReal = String.valueOf(valorRespuesta);

        try {
            switch (regla.getOperador()) {
                case IGUAL_A:
                    return valorReal.equalsIgnoreCase(valorEsperado);
                case DIFERENTE_DE:
                    return !valorReal.equalsIgnoreCase(valorEsperado);
                case CONTIENE:
                    return valorReal.toLowerCase().contains(valorEsperado.toLowerCase());
                case NO_CONTIENE:
                    return !valorReal.toLowerCase().contains(valorEsperado.toLowerCase());
                case MAYOR_QUE:
                    return Double.parseDouble(valorReal) > Double.parseDouble(valorEsperado);
                case MENOR_QUE:
                    return Double.parseDouble(valorReal) < Double.parseDouble(valorEsperado);
                case MAYOR_O_IGUAL_QUE:
                    return Double.parseDouble(valorReal) >= Double.parseDouble(valorEsperado);
                case MENOR_O_IGUAL_QUE:
                    return Double.parseDouble(valorReal) <= Double.parseDouble(valorEsperado);
                default:
                    return false;
            }
        } catch (NumberFormatException e) {
            throw new com.zendov.core.exceptions.BadRequestException(
                    "No se pudo evaluar la regla de tarifa para el campo '" + regla.getCampo() +
                            "': los valores ('" + valorReal + "', '" + valorEsperado + "') no son numéricos.");
        }
    }
}
