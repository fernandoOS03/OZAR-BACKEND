package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;

public record PricingRuleDTO(
                String id,
                String nombre,
                String rule,
                String targetField,
                String condition,
                String derivedFunctionType,
                Integer referenceYear,
                String adjustmentType,
                BigDecimal discount) {
}
