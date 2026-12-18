package com.zendov.modulos.pagos.services;

import com.zendov.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum;
import com.zendov.modulos.pagos.models.CondicionTarifa;
import com.zendov.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.shared.services.CatalogoService;
import com.zendov.shared.utils.EdadHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class TarifaEvaluatorService {

    private final CatalogoService catalogoService;

    public TarifaEvaluatorService() {
        this.catalogoService = null;
    }

    @Autowired
    public TarifaEvaluatorService(CatalogoService catalogoService) {
        this.catalogoService = catalogoService;
    }

    public TarifaConfigEntity evaluarTarifa(ParticipantsEntity participante, List<TarifaConfigEntity> tarifas) {
        if (participante == null || tarifas == null || tarifas.isEmpty()) {
            return null;
        }

        Map<String, Object> respuestas = participante.getRespuestasDinamicas();

        List<TarifaConfigEntity> tarifasOrdenadas = new ArrayList<>(tarifas);
        // Sort by priority (higher number = higher priority)
        tarifasOrdenadas.sort(Comparator.comparingInt(TarifaConfigEntity::getPrioridad).reversed());

        for (TarifaConfigEntity tarifa : tarifasOrdenadas) {
            if (tarifa.isEsTarifaBase())
                continue;

            if (cumpleCondiciones(respuestas, tarifa.getReglasCondicionales())) {
                return tarifa;
            }
        }

        // En tarifas personalizadas, si el participante no cumple ninguna regla condicional:
        // NO hay fallback a tarifa base. Retorna null para dejar al participante en PENDIENTE sin tarifa asignada.
        return null;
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

        // Evaluación de reglas por EDAD CALCULADA a partir de fecha de nacimiento
        if (regla.getTipoRegla() == TipoReglaTarifaEnum.EDAD_CALCULADA) {
            Integer edad = EdadHelper.calcularEdadDesdeRespuestas(respuestas, regla.getCampo(), LocalDate.now());
            if (edad == null) {
                return false;
            }
            try {
                double edadReal = edad.doubleValue();
                double valorEsperado = Double.parseDouble(regla.getValor());
                switch (regla.getOperador()) {
                    case IGUAL_A:
                        return edadReal == valorEsperado;
                    case DIFERENTE_DE:
                        return edadReal != valorEsperado;
                    case MAYOR_QUE:
                        return edadReal > valorEsperado;
                    case MENOR_QUE:
                        return edadReal < valorEsperado;
                    case MAYOR_O_IGUAL_QUE:
                        return edadReal >= valorEsperado;
                    case MENOR_O_IGUAL_QUE:
                        return edadReal <= valorEsperado;
                    default:
                        return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }

        // Evaluación estándar de campo de formulario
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
                    return sonValoresCoincidentes(regla.getCampo(), valorReal, valorEsperado);
                case DIFERENTE_DE:
                    return !sonValoresCoincidentes(regla.getCampo(), valorReal, valorEsperado);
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
            return false;
        }
    }

    private boolean sonValoresCoincidentes(String campo, String valorReal, String valorEsperado) {
        if (valorReal == null || valorEsperado == null) return false;
        if (valorReal.equalsIgnoreCase(valorEsperado)) return true;

        // Si es campo de país, admitir equivalencia entre código ISO (ej. 'PE') y nombre (ej. 'Perú' / 'Peru')
        if (campo != null && (campo.equalsIgnoreCase("pais") || campo.toLowerCase().contains("pais") || campo.equalsIgnoreCase("country"))) {
            if (catalogoService != null) {
                var p1 = catalogoService.buscarPais(valorReal);
                var p2 = catalogoService.buscarPais(valorEsperado);
                if (p1.isPresent() && p2.isPresent()) {
                    return p1.get().codigo().equalsIgnoreCase(p2.get().codigo());
                }
            }
        }
        return false;
    }
}
