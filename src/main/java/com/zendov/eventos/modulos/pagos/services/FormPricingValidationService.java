package com.zendov.eventos.modulos.pagos.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.zendov.eventos.core.exceptions.BadRequestException;
import com.zendov.eventos.core.exceptions.ResourceNotFoundException;
import com.zendov.eventos.modulos.formularios.entities.FormularioCampoEntity;
import com.zendov.eventos.modulos.pagos.dtos.FormularioCalculoResponseDTO;
import com.zendov.eventos.modulos.pagos.dtos.FormularioSubmissionDTO;
import com.zendov.eventos.modulos.pagos.dtos.PricingRuleDTO;
import com.zendov.eventos.modulos.pagos.dtos.PricingRulesConfigDTO;
import com.zendov.eventos.modulos.pagos.entities.AccountPayEntity;
import com.zendov.eventos.modulos.pagos.entities.TarifaConfigEntity;
import com.zendov.eventos.shared.enums.MonedasEnum;
import com.zendov.eventos.modulos.pagos.repositories.AccountPayRepository;
import com.zendov.eventos.modulos.participantes.entities.ParticipantsEntity;
import com.zendov.eventos.modulos.participantes.repositories.ParticipantRepository;
import com.zendov.eventos.shared.enums.EstadoPagoEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class FormPricingValidationService {

    private final ParticipantRepository participantRepository;
    private final AccountPayRepository accountPayRepository;

    @Transactional
    public FormularioCalculoResponseDTO procesarEnvioYGenerarCobroPendiente(
            FormularioSubmissionDTO submission,
            List<FormularioCampoEntity> campos,
            PricingRulesConfigDTO pricingConfig
    ) {
        if (submission == null || submission.participanteId() == null) {
            throw new BadRequestException("Los datos de envío o el ID del participante no pueden ser nulos.");
        }

        ParticipantsEntity participante = participantRepository.findById(submission.participanteId())
                .orElseThrow(() -> new ResourceNotFoundException("Participante no encontrado con ID: " + submission.participanteId()));

        Map<String, Object> respuestas = submission.respuestas() != null ? submission.respuestas() : Collections.emptyMap();

        // 1. Filtrar respuestas activas según preguntas condicionales (dependsOn / triggerValue)
        Map<String, Object> respuestasValidas = filtrarRespuestasCondicionales(campos, respuestas);

        // 2. Recálculo autoritativo del precio en el backend
        List<String> reglasAplicadas = new ArrayList<>();
        BigDecimal precioFinal = recalcularPrecioFinal(pricingConfig, respuestasValidas, reglasAplicadas);

        BigDecimal basePrice = pricingConfig != null && pricingConfig.basePrice() != null
                ? pricingConfig.basePrice()
                : precioFinal;
        BigDecimal totalDescuento = basePrice.subtract(precioFinal).max(BigDecimal.ZERO);

        log.info("Precio final calculado para participante {}: {} {} (Declarado por cliente: {})",
                participante.getId(), precioFinal, (pricingConfig != null ? pricingConfig.moneda() : "USD"),
                submission.precioEstimadoFrontend());

        // 3. Persistir respuestas válidas saneadas en el participante
        participante.setRespuestasDinamicas(respuestasValidas);
        participantRepository.save(participante);

        // 4. Crear o actualizar la cuenta de pago en estado PENDIENTE
        MonedasEnum moneda = parsearMoneda(pricingConfig != null ? pricingConfig.moneda() : "USD");
        AccountPayEntity cuenta = registrarCuentaPagoPendiente(participante, precioFinal, moneda);

        return new FormularioCalculoResponseDTO(
                cuenta.getId(),
                participante.getId(),
                basePrice,
                precioFinal,
                totalDescuento,
                moneda.name(),
                cuenta.getEstado().name(),
                reglasAplicadas
        );
    }

    /**
     * Calcula la tarifa estimada completa a partir de la TarifaConfigEntity base/condicional
     * más los recargos o descuentos derivados de las respuestas del formulario.
     */
    public BigDecimal calcularTarifaTotalConFormulario(
            TarifaConfigEntity tarifaConfig,
            MonedasEnum moneda,
            List<PricingRuleDTO> reglasFormulario,
            Map<String, Object> respuestas,
            List<String> reglasAplicadas
    ) {
        if (tarifaConfig == null || tarifaConfig.getPrecios() == null) {
            return BigDecimal.ZERO;
        }

        BigDecimal precioBase = tarifaConfig.getPrecios().getOrDefault(moneda, BigDecimal.ZERO);
        PricingRulesConfigDTO config = new PricingRulesConfigDTO(
                precioBase,
                moneda != null ? moneda.name() : "USD",
                reglasFormulario
        );

        return recalcularPrecioFinal(config, respuestas, reglasAplicadas);
    }

    public Map<String, Object> filtrarRespuestasCondicionales(
            List<FormularioCampoEntity> campos,
            Map<String, Object> respuestas
    ) {
        if (campos == null || campos.isEmpty()) {
            return new HashMap<>(respuestas != null ? respuestas : Collections.emptyMap());
        }

        Map<String, Object> respuestasSeguras = respuestas != null ? respuestas : Collections.emptyMap();
        Map<String, Object> validas = new HashMap<>();

        for (FormularioCampoEntity campo : campos) {
            String dependsOn = null;
            JsonNode triggerNode = null;

            JsonNode reglas = campo.getReglasValidacion();
            if (reglas != null) {
                if (reglas.hasNonNull("dependsOn")) {
                    dependsOn = reglas.get("dependsOn").asText();
                    triggerNode = reglas.get("triggerValue");
                } else if (reglas.hasNonNull("condicion") && reglas.get("condicion").hasNonNull("campoPadreLlave")) {
                    JsonNode cond = reglas.get("condicion");
                    dependsOn = cond.get("campoPadreLlave").asText();
                    triggerNode = cond.get("valorEsperado");
                }
            }

            // Si tiene dependencia, verificar si la condición del padre se cumple
            if (dependsOn != null && !dependsOn.isBlank()) {
                Object padreValor = respuestasSeguras.get(dependsOn);
                if (!coincideTrigger(padreValor, triggerNode)) {
                    // Condición no cumplida: el campo hijo se descarta
                    continue;
                }
            }

            Object valor = respuestasSeguras.get(campo.getLlave());
            boolean esRequerido = Boolean.TRUE.equals(campo.getRequerido());

            if (esRequerido && (valor == null || valor.toString().trim().isEmpty())) {
                throw new BadRequestException("El campo requerido '" + campo.getLlave() + "' no fue completado.");
            }

            if (valor != null) {
                validas.put(campo.getLlave(), valor);
            }
        }

        return validas;
    }

    private boolean coincideTrigger(Object actual, JsonNode esperadoNode) {
        if (actual == null || esperadoNode == null || esperadoNode.isNull()) {
            return false;
        }

        String strActual = String.valueOf(actual).trim();

        if (esperadoNode.isArray()) {
            for (JsonNode item : esperadoNode) {
                if (item.asText().trim().equalsIgnoreCase(strActual)) {
                    return true;
                }
            }
            return false;
        }

        return esperadoNode.asText().trim().equalsIgnoreCase(strActual);
    }

    public BigDecimal recalcularPrecioFinal(
            PricingRulesConfigDTO pricingConfig,
            Map<String, Object> respuestas,
            List<String> reglasAplicadas
    ) {
        if (pricingConfig == null || pricingConfig.basePrice() == null) {
            return BigDecimal.ZERO;
        }

        BigDecimal precioActual = pricingConfig.basePrice();

        if (pricingConfig.rules() == null || pricingConfig.rules().isEmpty()) {
            return precioActual.setScale(2, RoundingMode.HALF_UP);
        }

        Map<String, Object> respuestasSeguras = respuestas != null ? respuestas : Collections.emptyMap();

        for (PricingRuleDTO rule : pricingConfig.rules()) {
            if (!respuestasSeguras.containsKey(rule.targetField())) {
                continue;
            }

            Object valor = resolverValorCampo(rule, respuestasSeguras.get(rule.targetField()));
            if (valor == null) {
                continue;
            }

            if (evaluarCondicion(valor, rule.condition())) {
                BigDecimal valorAjuste = rule.discount() != null ? rule.discount() : BigDecimal.ZERO;
                String tipoAjuste = rule.adjustmentType() != null ? rule.adjustmentType().toUpperCase().trim() : "";

                switch (tipoAjuste) {
                    case "PERCENTAGE_DISCOUNT", "DESCUENTO_PORCENTUAL" -> {
                        BigDecimal descuento = precioActual
                                .multiply(valorAjuste)
                                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        precioActual = precioActual.subtract(descuento).max(BigDecimal.ZERO);
                    }
                    case "FIXED_DISCOUNT", "DESCUENTO_FIJO" -> {
                        BigDecimal descuento = valorAjuste.min(precioActual);
                        precioActual = precioActual.subtract(descuento).max(BigDecimal.ZERO);
                    }
                    case "OVERRIDE_PRICE", "PRECIO_FIJO" -> {
                        precioActual = valorAjuste.max(BigDecimal.ZERO);
                    }
                    case "SURCHARGE", "FIXED_SURCHARGE", "RECARGO", "RECARGO_FIJO" -> {
                        precioActual = precioActual.add(valorAjuste);
                    }
                    case "PERCENTAGE_SURCHARGE", "RECARGO_PORCENTUAL" -> {
                        BigDecimal recargo = precioActual
                                .multiply(valorAjuste)
                                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                        precioActual = precioActual.add(recargo);
                    }
                    default -> log.warn("Tipo de ajuste de precio no reconocido: {}", rule.adjustmentType());
                }

                if (reglasAplicadas != null) {
                    reglasAplicadas.add(rule.id() != null ? rule.id() : rule.nombre());
                }
            }
        }

        return precioActual.setScale(2, RoundingMode.HALF_UP);
    }

    public Object resolverValorCampo(PricingRuleDTO rule, Object rawValue) {
        if (rawValue == null) return null;

        boolean isAgeRule = "AGE".equalsIgnoreCase(rule.rule()) ||
                "CURRENT_YEAR_MINUS_VALUE".equalsIgnoreCase(rule.derivedFunctionType()) ||
                "CALCULATE_AGE_FROM_YEAR".equalsIgnoreCase(rule.derivedFunctionType());

        if (isAgeRule) {
            try {
                String str = String.valueOf(rawValue).trim();
                // Si es año de 4 dígitos
                int birthYear = Integer.parseInt(str);
                int referenceYear = rule.referenceYear() != null ? rule.referenceYear() : Year.now().getValue();
                return referenceYear - birthYear;
            } catch (NumberFormatException e) {
                // Podría ser fecha ISO YYYY-MM-DD
                try {
                    java.time.LocalDate date = java.time.LocalDate.parse(String.valueOf(rawValue).trim());
                    int referenceYear = rule.referenceYear() != null ? rule.referenceYear() : Year.now().getValue();
                    return referenceYear - date.getYear();
                } catch (Exception ex) {
                    return null;
                }
            }
        }

        try {
            return Double.parseDouble(String.valueOf(rawValue).trim());
        } catch (NumberFormatException e) {
            return String.valueOf(rawValue).trim();
        }
    }

    public boolean evaluarCondicion(Object valor, String condicion) {
        if (valor == null || condicion == null || condicion.isBlank()) {
            return false;
        }

        String trimmed = condicion.trim();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("^([<>!=]=?)\\s*(.+)$").matcher(trimmed);
        if (!matcher.matches()) {
            return valor.toString().trim().equalsIgnoreCase(trimmed.replace("'", "").replace("\"", ""));
        }

        String operador = matcher.group(1);
        String targetStr = matcher.group(2).replace("'", "").replace("\"", "").trim();

        if (valor instanceof Number num) {
            try {
                double actual = num.doubleValue();
                double target = Double.parseDouble(targetStr);

                return switch (operador) {
                    case "<" -> actual < target;
                    case "<=" -> actual <= target;
                    case ">" -> actual > target;
                    case ">=" -> actual >= target;
                    case "==" -> actual == target;
                    case "!=" -> actual != target;
                    default -> false;
                };
            } catch (NumberFormatException e) {
                return false;
            }
        }

        String strActual = String.valueOf(valor).trim();
        return switch (operador) {
            case "==" -> strActual.equalsIgnoreCase(targetStr);
            case "!=" -> !strActual.equalsIgnoreCase(targetStr);
            default -> false;
        };
    }

    public AccountPayEntity registrarCuentaPagoPendiente(
            ParticipantsEntity participante,
            BigDecimal tarifaFinal,
            MonedasEnum moneda
    ) {
        AccountPayEntity cuenta = accountPayRepository.findByParticipanteId(participante.getId())
                .orElseGet(() -> {
                    AccountPayEntity nueva = new AccountPayEntity();
                    nueva.setParticipante(participante);
                    return nueva;
                });

        cuenta.setTarifaEstimada(tarifaFinal);
        cuenta.setTarifaCongelada(tarifaFinal);
        cuenta.setCodigoMoneda(moneda);
        if (cuenta.getTotalAbonado() == null) {
            cuenta.setTotalAbonado(BigDecimal.ZERO);
        }
        cuenta.setEstado(EstadoPagoEnum.PENDIENTE);

        return accountPayRepository.save(cuenta);
    }

    private MonedasEnum parsearMoneda(String codigo) {
        if (codigo == null) return MonedasEnum.USD;
        try {
            return MonedasEnum.valueOf(codigo.toUpperCase().trim());
        } catch (Exception e) {
            return MonedasEnum.USD;
        }
    }
}
