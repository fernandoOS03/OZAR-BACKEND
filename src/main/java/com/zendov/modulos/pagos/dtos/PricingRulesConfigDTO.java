package com.zendov.modulos.pagos.dtos;

import java.math.BigDecimal;
import java.util.List;

public record PricingRulesConfigDTO(
                BigDecimal basePrice,
                String moneda,
                List<PricingRuleDTO> rules) {
}
