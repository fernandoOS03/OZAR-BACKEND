package com.zendov.eventos.modulos.fotochecks.dtos;

public record FotocheckRuleDTO(
        String expression,
        String field,
        String operator,
        String value,
        String property,
        String result
) {
}
