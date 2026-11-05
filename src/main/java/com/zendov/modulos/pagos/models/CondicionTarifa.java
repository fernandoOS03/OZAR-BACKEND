package com.zendov.modulos.pagos.models;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CondicionTarifa {
    private String campo;
    private OperadorCondicionEnum operador;
    private String valor;
}
