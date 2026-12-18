package com.zendov.modulos.pagos.models;

import com.zendov.modulos.pagos.enums.TipoReglaTarifaEnum;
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

    @Builder.Default
    private TipoReglaTarifaEnum tipoRegla = TipoReglaTarifaEnum.CAMPO_FORMULARIO;

    public CondicionTarifa(String campo, OperadorCondicionEnum operador, String valor) {
        this.campo = campo;
        this.operador = operador;
        this.valor = valor;
        this.tipoRegla = TipoReglaTarifaEnum.CAMPO_FORMULARIO;
    }
}
