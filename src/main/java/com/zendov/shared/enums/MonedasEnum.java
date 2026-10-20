package com.zendov.shared.enums;

public enum MonedasEnum {

    PEN("S/", "Sol Peruano"),
    USD("$", "Dólar Estadounidense"),
    EUR("€", "Euro"),
    CLP("$", "Peso Chileno"),
    COP("$", "Peso Colombiano"),
    MXN("$", "Peso Mexicano"),
    BRL("R$", "Real Brasileño"),
    ARS("$", "Peso Argentino");

    private final String simbolo;
    private final String nombre;

    MonedasEnum(String simbolo, String nombre) {
        this.simbolo = simbolo;
        this.nombre = nombre;
    }

    public String getSimbolo() {
        return simbolo;
    }

    public String getNombre() {
        return nombre;
    }

    @Override
    public String toString() {
        return simbolo + " " + nombre;
    }
}
